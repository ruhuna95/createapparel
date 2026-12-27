"""Aggregate material trials by JVM, environment, mode and view. Archive only complete pairs."""
import argparse
import json
import re
import subprocess
import zipfile
from collections import defaultdict
from statistics import median

from flex_report import write, REFERENCE
from materials import CASES
from summary import RAW, ROOT, row, stats


def collect(name, env, final):
    for path in sorted(RAW.glob(name + "-*/*/*.json")):
        variant, trial = path.parent.parent.name[len(name)+1:].rsplit("-", 1)
        data = json.loads(path.read_text(encoding="utf8"))
        case = path.stem[:-2]
        kind = data["mode"]
        if name == "matpilot" and variant == "after":
            variant = "prep"
        info = dict(env=env, case=case, kind=kind, variant=variant, trial=int(trial))
        entry = dict(**info, **row(path))
        if data["actualHeight"] != 720 or data["warmup"] < 200 or data["droppedItems"]:
            raise ValueError(path)
        n = entry["frames"]
        if not case.startswith("W") and data["packages"]:
            raise ValueError(path)
        if final:
            if entry["loaded"] != (500 if case in ("C500", "W08") else 100):
                raise ValueError("Citizen count " + str(path))
            if case.startswith("W") and not data.get("publicationNs"):
                raise ValueError("No publications " + str(path))
            if ("embeddium" in str(data["mods"]).lower()) != (env == "embeddium"):
                raise ValueError("Mods " + str(path))
            if n < (220 if kind == "performance" else 110) or entry["seconds"] < (18 if kind == "performance" else 10):
                raise ValueError("Incomplete run " + str(path))
        entry.update(packages=data["packages"], allocKiBFrame=data["allocated"]/1024/n,
                     resizeRetry=int(data["retriedSize"]), **stats(data.get("publicationNs", []), "publication"))
        for key in ("freeVRAMKiB", "freeVRAMEndKiB","previousFrameBusy","fencePolls"):
            if key in data:
                entry[key] = data[key]
        for key, value in data.get("far",{}).items():
            entry["far."+key] = value
        detail = []
        if kind == "profile":
            if "renderCpuNs" in data:
                entry["renderCpuMs"] = data["renderCpuNs"]/1e6/n
            values = data["materials"]
            for view in ("main", "mirror"):
                for lod in range(4):
                    measures = {}
                    for key, value in values.items():
                        prefix, field = key.split(".")
                        if prefix != view + str(lod):
                            continue
                        value /= n
                        if field == "ns" or field.endswith("Ns"):
                            value /= 1e6
                            field = field[:-2]+"Ms" if field != "ns" else "totalMs"
                        measures[field] = value
                        label = view+"."+field
                        entry[label] = entry.get(label,0) + value
                    if final and measures["citizens"] != data["lodMainMirror"][lod+(4 if view=="mirror" else 0)]/n:
                        raise ValueError("LOD attribution " + str(path))
                    detail.append(dict(**info, view=view, lod=lod, **measures))
            if final and not entry["main.draws"]:
                raise ValueError("No material events " + str(path))
        yield path, entry, detail


def compare(records, before="before", after="after"):
    grouped = defaultdict(list)
    for r in records:
        grouped[r["env"],r["case"],r["kind"],r["variant"]].append(r)
    for (env,case,mode,variant), group in sorted(grouped.items()):
        row = dict(env=env,case=case,kind=mode,variant=variant,n=len(group))
        for key in dict.fromkeys(k for r in group for k in r):
            if key != "trial" and all(isinstance(r.get(key,0),(float,int)) for r in group):
                row[key] = median(r.get(key,0) for r in group)
        if variant == after:
            base = {r["trial"]:r for r in grouped.get((env,case,mode,before),[])}
            for k in ("fps","ftAvg","ft95","ft99","low1","allocKiBFrame","main.draws","mirror.draws","citizen.ms","publicationAvg"):
                d = [(1 if k in ("fps","low1") else -1)*100*(r[k]/base[r["trial"]][k]-1) for r in group
                     if k in r and base.get(r["trial"],{}).get(k)]
                if d:
                    row[k+"GainPct"] = median(d)
                    row[k+"MinGainPct"] = min(d)
        yield row


def archive(output, batch, paths, csvs, phase=4, reference="Phase 3 vert2.zip"):
    temp = output / (batch + ".tmp")
    with zipfile.ZipFile(temp,"w",zipfile.ZIP_DEFLATED) as z:
        z.writestr("reference.txt", REFERENCE + "\n" + reference + "\n")
        z.writestr("production.diff",subprocess.check_output(["git","diff",REFERENCE,"--","src/main/java"],cwd=ROOT))
        for name in subprocess.check_output(["git","ls-files","--others","--exclude-standard","src/main/java"],
                                             cwd=ROOT,text=True).splitlines():
            z.write(ROOT / name,name)
        for path in (ROOT / "src/test").rglob("*"):
            if path.is_file() and path.suffix in (".md",".gradle",".java",".json",".py",".ps1"):
                z.write(path,path.relative_to(ROOT))
        for path in csvs:
            z.write(path,path.name)
        for path in (ROOT / "run/performance/client/config").glob("createapparel-*.toml"):
            z.write(path,"environment/"+path.name)
        for path in (ROOT / f"build/performance/phase{phase}/qa").glob("*"):
            if path.is_file():
                z.write(path,"qa/"+path.name)
        for path in paths:
            for f in (path,path.with_suffix(".png")):
                if f.exists():
                    z.write(f,f.relative_to(RAW))
    with zipfile.ZipFile(temp) as z:
        if z.testzip() or any(z.read(p.relative_to(RAW).as_posix()) != p.read_bytes() for p in paths):
            raise ValueError("Archive verification failed")
    temp.replace(output / (batch + ".zip"))


if __name__ == "__main__":
    args = argparse.ArgumentParser()
    args.add_argument("--batch",required=True)
    args.add_argument("--extra",nargs="*",default=[])
    args.add_argument("--archive",action="store_true")
    opts = args.parse_args()
    if not all(re.fullmatch("mat[a-zA-Z0-9_]+",s) for s in [opts.batch,*opts.extra]):
        args.error("Use a distinct material batch")
    output = ROOT / ("docs-private/ai-context/performance/v0.2.0" if opts.archive else "build/performance/phase4")
    output.mkdir(parents=True,exist_ok=True)
    paths, csvs, records, lods = [], [], [], []
    for name, env in [(opts.batch,"standard"),(opts.batch+"emb","embeddium")]:
        for path, record, detail in collect(name,env,True):
            paths.append(path)
            records.append(record)
            lods.extend(detail)
    if opts.archive:
        required = {(env,c,m,v,i) for env in ("standard","embeddium") for c in CASES for v in ("before","after")
                    for m in ("performance","profile") for i in (range(1,4) if m=="performance" else [1])}
        actual = {(r["env"],r["case"],r["kind"],r["variant"],r["trial"]) for r in records}
        if not required <= actual or len(records)!=len(actual):
            args.error("Incomplete or duplicate trials")
    def emit(suffix, entries):
        if entries:
            csvs.append(output / (opts.batch+suffix+".csv"))
            write(csvs[-1],entries)
    emit("",records)
    emit("-medians",list(compare(records)))
    emit("-lod",lods)
    for extra in opts.extra:
        raw, rows, detail = zip(*collect(extra,"embeddium" if extra.endswith("emb") else "standard",False))
        paths.extend(raw)
        emit("-"+extra,rows)
        emit("-"+extra+"-lod",[r for block in detail for r in block])
    if opts.archive:
        archive(output,opts.batch,paths,csvs)
    print(len(records),"final trials",len(paths),"total windows",output)
