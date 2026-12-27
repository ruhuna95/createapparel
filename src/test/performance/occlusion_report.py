"""Aggregate paired occlusion trials without pooling frames between JVMs."""
import argparse
import json
import re
from collections import defaultdict
from statistics import median

from flex_report import write
from material_report import collect, archive
from summary import ROOT, stats


def gather(batch, final):
    env = "embeddium" if batch.endswith("emb") else "standard"
    for path, entry, detail in collect(batch, env, False):
        data = json.loads(path.read_text(encoding="utf8"))
        n = entry["frames"]
        if ("embeddium" in str(data["mods"])) != (env == "embeddium"):
            raise ValueError(path)
        if final and (n < 160 or entry["seconds"] < 15 or entry["loaded"] != 500):
            raise ValueError(path)
        counts = data["occlusion"]
        for field in ("candidates","scheduled","suspended","otherSuspended","proof","queries","late",
                      "focusOpen","focusWall","wallCapture","openCapture","recursive","moving","publishedOpen"):
            entry["mirror."+field] = counts.get(field,0)/n
        for field in ("resume","resumeEmpty","noCache","reveal","badReveal"):
            entry[field] = counts.get(field,0)
        for field in ("recoveryFrames","revealFrames"):
            times = data.get(field,[])
            if times:
                entry[field+".count"] = len(times)
                entry[field+".max"] = max(times)
                entry[field+".avg"] = sum(times)/len(times)
        for field in ("visibleIntervals","visibleAge","revealNs"):
            entry.update(stats(data.get(field,[]),field.replace("Ns","")))
        entry["checkUs"] = sum(entry.get(key+".ms",0) for key in ("occlusion","queryStart","queryEnd")) * 1000
        if "mirrorReload" in data:
            entry.update(data["mirrorReload"])
        if entry["variant"]=="depth":
            if counts.get("otherSuspended"):
                raise ValueError("Unexpected suppression "+str(path))
            if entry["case"] == "Mreload" and not all(entry.get(k) for k in ("unload","resources","restored")):
                raise ValueError("Reload check failed "+str(path))
            if entry["badReveal"] or entry["resumeEmpty"] or entry["reveal"] != entry.get("revealFrames.count", 0):
                raise ValueError("Missing reflection on reveal "+str(path))
            if entry["case"]=="W08_wall" and entry["mirror.wallCapture"] > .05:
                raise ValueError("Hidden scene still capturing "+str(path))
            if entry["case"] in ("W08","W08_slit","M11","Mglass","Mtrain","MVD") and entry["mirror.suspended"]:
                raise ValueError("Visible group suppressed "+str(path))
        yield path, entry, detail


def compare(rows):
    groups = defaultdict(list)
    for r in rows:
        groups[r["env"],r["case"],r["kind"],r["variant"]].append(r)
    for (env,case,kind,version), group in sorted(groups.items()):
        out = dict(env=env,case=case,kind=kind,variant=version,n=len(group))
        for k in dict.fromkeys(k for r in group for k in r):
            if k!="trial" and all(isinstance(r.get(k,0),(float,int)) for r in group):
                out[k] = median(r.get(k,0) for r in group)
        if version=="depth":
            base = {r["trial"]:r for r in groups.get((env,case,kind,"base4"),[])}
            for k in ("fps","ftAvg","ft95","ft99","low1","allocKiBFrame","publicationAvg","mirror.wallCapture"):
                gains = [(1 if k in ("fps","low1") else -1)*100*(r[k]/base[r["trial"]][k]-1) for r in group
                         if k in r and base.get(r["trial"],{}).get(k)]
                if gains:
                    out[k+"GainPct"]=median(gains)
                    out[k+"MinGainPct"]=min(gains)
        yield out


if __name__=="__main__":
    args=argparse.ArgumentParser()
    args.add_argument("--batch",required=True)
    args.add_argument("--extra",nargs="*",default=[])
    args.add_argument("--archive",action="store_true")
    opts=args.parse_args()
    names = [opts.batch,opts.batch+"emb",*opts.extra]
    if not all(re.fullmatch("matoc[a-zA-Z0-9_]+",name) for name in names):
        args.error("Use a new matoc batch")
    out = ROOT / ("docs-private/ai-context/performance/v0.2.0" if opts.archive else "build/performance/phase5")
    out.mkdir(parents=True,exist_ok=True)
    paths, csvs, rows = [], [], []
    def emit(suffix, values):
        if not values:
            return
        csvs.append(out/(opts.batch+suffix+".csv"))
        write(csvs[-1],values)
    for name in names:
        trial = list(gather(name,name in names[:2]))
        if not trial:
            if opts.archive:
                args.error("No data for "+name)
            continue
        files, results, buckets = zip(*trial)
        paths.extend(files)
        if name in names[:2]:
            rows.extend(results)
        else:
            emit("-"+name,results)
            emit("-"+name+"-lod",[r for b in buckets for r in b])
    emit("",rows)
    emit("-medians",list(compare(rows)))
    if opts.archive:
        required={(env,c,v,i) for env in ("standard","embeddium") for c in ("W08","W08_wall","W08_blank","W08_mix")
                  for v in ("base4","depth") for i in (1,2,3)}
        actual={(r["env"],r["case"],r["variant"],r["trial"]) for r in rows if r["kind"]=="performance"}
        if not required<=actual or len(rows)!=len(actual):
            args.error("Missing or duplicate trials")
        archive(out,opts.batch,paths,csvs,phase=5,reference="Phase 4 mat2.zip")
    print(len(rows),"final performance windows",len(paths),"total",out)
