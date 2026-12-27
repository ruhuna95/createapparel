"""Summarize raw frame and server timings without mixing JVMs or modes."""
import csv
import json
import math
import re
import statistics
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
RAW = ROOT / "build/performance/phase0"


def stats(series, prefix):
    if not series:
        return {}
    data = sorted(series)
    ms = {prefix+"Avg": statistics.mean(data)/1e6, prefix+"Max": data[-1]/1e6}
    for p in (50, 95, 99):
        ms[prefix+str(p)] = data[math.ceil(len(data)*p/100)-1]/1e6
    if prefix == "ft":
        for label, portion in [("fps", 1), ("low1", .01), ("low01", .001)]:
            ms[label] = 1e9/statistics.mean(data[-math.ceil(len(data)*portion):])
    return ms


def union(boxes):
    xs = sorted({x for a,b,c,d in boxes for x in (a,c)})
    result = 0
    for left, right in zip(xs, xs[1:]):
        top = -1
        for y1,y2 in sorted((b,d) for a,b,c,d in boxes if a<=left and c>=right):
            result += (right-left)*max(0,y2-max(top,y1))
            top = max(top,y2)
    return result


def row(path):
    data = json.loads(path.read_text(encoding="utf8"))
    frames, ticks = data.get("framesNs", []), data["ticksNs"]
    seconds = data.get("wallNs", sum(frames))/1e9
    n = len(frames) or len(ticks)
    gc = data.get("gcMs", [])
    r = dict(batch=path.parent.parent.name, mode=path.parent.name, id=data["id"], seconds=seconds,
             frames=len(frames), ticks=len(ticks), tps=len(ticks)/seconds, **stats(frames,"ft"), **stats(ticks,"mspt"),
             heapMiB=data["heap"][1]/2**20, peakMiB=data["heap"][2]/2**20, allocMiBs=data["allocated"]/seconds/2**20,
             gc=data.get("collections",len(gc)), gcMs=data.get("pauseMs",sum(gc)), gcMaxMs=max(gc,default=0) if frames else "")
    for name in ("loaded","serverCount","inRange","tracked","active","offers","stocked","selected","currency","distinctMeshes"):
        if name in data:
            r[name] = data[name]
    lod = data.get("lodMainMirror", [])
    for i,count in enumerate(data.get("displayMainMirror",[])):
        r["display"+str(i)] = count/n
    for i,count in enumerate(lod):
        r["draw"+str(i)] = count/n
    if lod:
        r["rendered"],r["reflected"]=sum(lod[:4])/n,sum(lod[4:])/n
        r["passedCull"] = data.get("passedCull",0)/n
    for label, (calls, inc, exc) in data.get("timers",{}).items():
        r[label+".calls"] = calls/n
        r[label+".ms"] = inc/n/1e6
        r[label+".self"] = exc/n/1e6
    counts = {key:v[0] for key,v in data.get("count",{}).items()}
    for key,count in counts.items():
        r["n."+key] = count/n
    for i in range(4):
        count = counts.get("queries"+str(i),0)
        if count:
            r["gpuMs"+str(i)] = counts["gpuNs"+str(i)]/count/1e6
    for name in ("mainMirror","multiple"):
        if counts.get(name):
            for suffix in ("Mesh","Lod","Time","Pose","ShareLower"):
                r[name+suffix+"%"] = 100*counts.get(name+suffix,0)/counts[name]
    if "timers" in data:
        r["pubHz"] = counts.get("published",0)/seconds
        if data["publicationNs"]:
            r["intervalMs"] = statistics.mean(data["publicationNs"])/1e6
        if data["areas"]:
            unions = [union(rects) for _,rects,box in data["areas"]]
            bounds = [union([box]) for _,rects,box in data["areas"]]
            if sum(bounds):
                r["occupancy%"] = 100*sum(unions)/sum(bounds)
    for key,(tests,hits,runs,longest) in data.get("match",{}).items():
        if tests:
            r[key+".tests"]=tests
            r[key+".hits"]=hits
            r[key+"%"]=100*hits/tests
            r[key+".meanRun"]=hits/max(1,runs)
            r[key+".maxRun"]=longest
    for line in data.get("profile", "").splitlines():
        match = re.match(r"(\w+) calls=(\d+) totalMs=([\d.]+) exclusiveMs=([\d.]+)", line)
        if match:
            name, calls, total, exclusive = match.groups()
            r[name+".calls"] = int(calls)/n
            r[name+".ms"] = float(total)/n
            r[name+".self"] = float(exclusive)/n
    for hit, miss in [("hit", "miss"), ("refHit", "refMiss"), ("garmentHit", "garmentMiss")]:
        accesses = counts.get(hit, 0) + counts.get(miss, 0)
        if accesses:
            r[hit+"%"] = 100*counts.get(hit, 0)/accesses
    commerce = data.get("commerce", {})
    r.update({"shop."+k:v for k,v in commerce.items()})
    if commerce.get("choose"):
        r["shop.usPerChoice"] = commerce["chooseNs"]/1000/commerce["choose"]
    if commerce.get("search"):
        r["shop.duplicateRange%"] = 100*commerce.get("duplicateRange",0)/commerce["search"]
    return {k:round(v,6) if isinstance(v,float) else v for k,v in r.items()}


def summarize(raw, dest):
    rows = [row(path) for path in sorted(raw.glob("*/*/*.json"))]
    fields = list(dict.fromkeys(k for r in rows for k in r))
    with dest.open("w",newline="",encoding="utf8") as out:
        writer=csv.DictWriter(out,fields)
        writer.writeheader()
        writer.writerows(rows)
    return rows


if __name__ == "__main__":
    raw = Path(sys.argv[1]) if len(sys.argv)>1 else RAW
    rows = summarize(raw,raw/"summary.csv")
    print(len(rows),"conditions")
    for r in rows[-6:]:
        print(*(r.get(k,"-") for k in ("mode","id","frames","seconds","fps","low1","msptAvg")))
