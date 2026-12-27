"""Collect independent vertex trials, profile decompositions and rendering checks."""
import argparse
import json
import re
import subprocess
import zipfile
from statistics import median

from flex_report import write, REFERENCE
from vertices import CASES, MODES
from summary import RAW, ROOT, row, stats

VERSIONS = ("before", "after", "lod")


def collect(batch, final):
    for path in sorted(RAW.glob(batch + "-*/*/*.json")):
        folder = path.parent.parent.name
        variant, trial = folder[len(batch)+1:].rsplit("-", 1)
        case = path.stem.rsplit("-", 1)[0]
        data = json.loads(path.read_text(encoding="utf8"))
        mode = data["mode"]
        entry = dict(case=case, trial=int(trial), variant=variant, kind=mode, **row(path))
        if data["actualHeight"] != 720 or data["warmup"] < 200 or data["droppedItems"]:
            raise ValueError(path)
        if final:
            if entry["seconds"] < 30 or entry["frames"] < 1000 or variant not in VERSIONS:
                raise ValueError(path)
            if entry["loaded"] != {"C100":100, "CA03":100, "CG06":100, "C500":500, "W06":100, "W08":500}.get(case,0):
                raise ValueError("Citizen count " + str(path))
        entry["packages"] = data["packages"]
        if "retriedSize" in data:
            entry["resizeRetry"] = int(data["retriedSize"])
        if not case.startswith("W") and entry["packages"]:
            raise ValueError("Package in " + str(path))
        entry["allocKiBFrame"] = data["allocated"] / 1024 / entry["frames"]
        if mode == "profile":
            entry.update(data["flexCache"])
            for view in ("", "reflection."):
                if variant not in ("split", "split_after"):
                    entry[view+"vertices"] = sum(entry.get("n."+view+k+"Vertices", 0) for k in ("flex","env","rigid","fallback"))
                entry[view+"bufferMs"] = sum(entry.get(view+k+".ms", 0) for k in ("bufferSwitch","bufferSame"))
            if case.startswith("W") and final and not data["publicationNs"]:
                raise ValueError("Mirror " + str(path))
            entry.update(stats(data["publicationNs"], "publication"))
        yield path, entry


def compare(rows):
    for case in CASES:
        for mode in MODES:
            group = [r for r in rows if r["case"] == case and r["kind"] == mode]
            for version, previous in zip(VERSIONS, (None, "before", "after")):
                selected = [r for r in group if r["variant"] == version]
                if not selected:
                    continue
                entry = dict(case=case, kind=mode, variant=version, n=len(selected))
                for key in dict.fromkeys(k for r in selected for k in r):
                    if key != "trial" and all(isinstance(r.get(key,0),(float,int)) for r in selected):
                        entry[key] = median(r.get(key,0) for r in selected)
                base = {r["trial"]:r for r in group if r["variant"] == previous}
                for metric in ("ftAvg","ft95","ft99","allocKiBFrame","flexSubmit.ms","citizen.ms","vertices","envelope.ms"):
                    delta = [100*(1-r[metric]/base[r["trial"]][metric]) for r in selected
                             if metric in r and base.get(r["trial"],{}).get(metric)]
                    if delta:
                        entry[metric+"SavedPct"] = median(delta)
                        entry[metric+"MinSavedPct"] = min(delta)
                yield entry


def archive(dest, batch, files, csvs):
    tmp = dest / (batch + ".tmp")
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("reference.txt", REFERENCE + "\nPhase 2 rack2.zip\n")
        z.writestr("production.diff", subprocess.check_output(["git","diff",REFERENCE,"--","src/main/java"],cwd=ROOT))
        for name in subprocess.check_output(["git","ls-files","--others","--exclude-standard","src/main/java"],
                                             cwd=ROOT,text=True).splitlines():
            z.write(ROOT / name,name)
        for p in [*ROOT.glob("src/test/performance/**/*"), ROOT / "src/test/citizen-gauge-tests.gradle",
                  ROOT / "src/test/README.md", *ROOT.glob("src/test/**/FlexibleGeometryCacheTest.java"),
                  *ROOT.glob("src/test/gauge/**/GaugeClientTestLauncher.java"), *ROOT.glob("src/test/gauge/**/GaugeTestSelection.java")]:
            if p.is_file() and p.suffix in (".md",".java",".gradle",".json",".py"):
                z.write(p,p.relative_to(ROOT))
        for p in csvs:
            z.write(p,p.name)
        for p in (ROOT / "run/performance/client/config").glob("createapparel-*.toml"):
            z.write(p,"environment/"+p.name)
        for p in (ROOT / "build/performance/phase3/qa").glob("*"):
            if p.is_file():
                z.write(p,"qa/"+p.name)
        for p in files:
            for f in (p,p.with_suffix(".png")):
                if f.exists():
                    z.write(f,f.relative_to(RAW))
    with zipfile.ZipFile(tmp) as z:
        if z.testzip() or any(z.read(p.relative_to(RAW).as_posix()) != p.read_bytes() for p in files):
            raise ValueError("Archive verification failed")
    tmp.replace(dest / (batch + ".zip"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--batch", required=True)
    parser.add_argument("--archive", action="store_true")
    parser.add_argument("--extra", nargs="*", default=[])
    opts = parser.parse_args()
    for name in [opts.batch,*opts.extra]:
        if not re.fullmatch("vert[a-zA-Z0-9_]+", name):
            parser.error("Use a distinct vertex batch")
    paths, records = zip(*collect(opts.batch, True))
    if opts.archive:
        required = {(v,i,c,m) for v in VERSIONS for i in (1,2,3) for c in CASES for m in MODES}
        actual = {(r["variant"],r["trial"],r["case"],r["kind"]) for r in records}
        if not required <= actual or len(records)!=len(actual):
            parser.error("Incomplete or duplicated windows")
    output = ROOT / ("docs-private/ai-context/performance/v0.2.0" if opts.archive else "build/performance/phase3")
    output.mkdir(parents=True,exist_ok=True)
    csvs = [output / (opts.batch + suffix) for suffix in (".csv","-medians.csv")]
    write(csvs[0],records)
    write(csvs[1],list(compare(records)))
    for extra in opts.extra:
        files, rows = zip(*collect(extra,False))
        paths += files
        csvs.append(output / (opts.batch+"-"+extra+".csv"))
        write(csvs[-1],rows)
        if any(r["variant"] == "before" for r in rows) and len({r["trial"] for r in rows}) >= 3:
            medians = list(compare(rows))
            if medians:
                csvs.append(output / (opts.batch+"-"+extra+"-medians.csv"))
                write(csvs[-1],medians)
    if opts.archive:
        archive(output,opts.batch,paths,csvs)
    print(len(records),"windows",output)
