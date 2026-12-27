"""Aggregate Citizen page comparisons. Keep performance, probes and cold runs separate."""
import argparse
import json
import re
from statistics import mean

from flex_report import write
from material_report import archive, collect, compare
from summary import ROOT, stats

CASES = "C100 C500 CA03 Cmix CG06 W06 W08 W08_wall".split()


def validate(record, data, final):
    name = record["case"]
    if final:
        count = 500 if name in ("C500", "W08", "W08_wall") else 100
        if record["loaded"] != count or record["frames"] < 180 or record["seconds"] < 15:
            raise ValueError(data["id"])
        if name in ("W06","W08") and not data.get("publicationNs"):
            raise ValueError("No publications "+name)
        if name == "W08_wall" and record["wallCapture"] > .05:
            raise ValueError("Hidden captures")
    if record["kind"] == "profile":
        for view, start in (("main",0),("mirror",4)):
            observed = sum(data["lodMainMirror"][start:start+4])
            if abs(record[view+".citizens"]*record["frames"]-observed) > .01:
                raise ValueError("Missing LOD data "+name)
        if name in ("Mcart","Mship") and (not record.get("fixedVisible") or not record.get("fixedHidden") or record["suspended"]):
            raise ValueError("Moving blocker")
        if name=="Mship" and "valkyrienskies@2.4.11" not in data["mods"]:
            raise ValueError("VS2 not loaded")
        if name=="Mside" and (not record.get("recursiveVisible") or not record["suspended"]):
            raise ValueError("Recursive samples")
        if name in ("Mhold","Mlong","Mbusy"):
            if (not record.get("longReady") or record.get("longEmpty") or record["badReveal"]
                    or record["reveal"] != len(data["revealFrames"]) or (name=="Mhold" and record.get("continuous",0)<=120)):
                raise ValueError("Competition "+str(data.get("mirrorSamples")))


def enrich(record, data):
    n=record["frames"]
    for field in ("suspended","openCapture","wallCapture","recursive"):
        record[field] = data.get("occlusion",{}).get(field,0)/n
    for field in ("badReveal","reveal","resumeEmpty"):
        record[field] = data.get("occlusion",{}).get(field,0)
    record.update(data.get("mirrorSamples",{}))
    record.update(stats(data.get("visibleIntervals",[]),"visible"))
    record.update(stats(data.get("revealNs",[]),"revealMs"))
    if data.get("revealFrames"):
        record["maxRevealFrames"]=max(data["revealFrames"])
    pages=data.get("pages",[])
    if pages:
        hits=sum(t[3] for t in pages)
        misses=sum(t[4] for t in pages)
        record.update(maxHeads=max(t[0] for t in pages), maxLive=max(t[1] for t in pages),
                      hits=hits, misses=misses, hitRate=hits/max(1,hits+misses),
                      maxUploads=max(t[5] for t in pages), maxBytes=max(t[6] for t in pages))
        if record["maxHeads"]>128 or record["maxLive"]>225 or record["maxUploads"]>8:
            raise ValueError("Page capacity")
        if record["case"]=="Cmany":
            times=data["framesNs"]
            record.update(first20Ms=mean(times[:20])/1e6,last60Ms=mean(times[-60:])/1e6,
                          lastHits=pages[-1][3],lastMisses=pages[-1][4])


if __name__ == "__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--prefix",default="matsup")
    parser.add_argument("--archive",action="store_true")
    args=parser.parse_args()
    prefix=args.prefix
    if not re.fullmatch("matsup[a-zA-Z0-9_]*",prefix):
        parser.error("Use a new matsup prefix")
    target=ROOT/("docs-private/ai-context/performance/v0.2.0" if args.archive else "build/performance/phase6")
    target.mkdir(parents=True,exist_ok=True)
    batch=prefix+"2"
    paths, csvs, final = [], [], []
    def emit(suffix, rows):
        if rows:
            csvs.append(target/(batch+suffix+".csv"))
            write(csvs[-1],rows)
    for suffix in ("try","compose","checkemb","qa","long","hold","ship","view","viewemb","diag","diagemb","2","2emb"):
        env="embeddium" if suffix.endswith("emb") else "standard"
        essential=suffix in ("2","2emb")
        rows, detail=[], []
        for path, record, lods in collect(prefix+suffix,env,False):
            if suffix=="try" and record["variant"] not in ("base5","support","shared"):
                continue
            data=json.loads(path.read_text(encoding="utf8"))
            if ("embeddium" in str(data["mods"]).lower()) != (env=="embeddium"):
                raise ValueError(path)
            enrich(record,data)
            validate(record,data,essential)
            paths.append(path)
            rows.append(record)
            detail.extend(lods)
        if not rows and args.archive:
            parser.error("Missing "+suffix)
        if essential:
            final.extend(rows)
        else:
            emit("-"+suffix,rows)
            emit("-"+suffix+"-lod",detail)
    if args.archive:
        expected={(e,c,v,n) for e in ("standard","embeddium") for c in CASES for v in ("base5","shared") for n in (1,2,3)}
        actual={(r["env"],r["case"],r["variant"],r["trial"]) for r in final if r["kind"]=="performance"}
        if actual!=expected or len(final)!=len(expected):
            parser.error("Incomplete final comparison")
    emit("",final)
    emit("-medians",list(compare(final,"base5","shared")))
    if args.archive:
        archive(target,batch,paths,csvs,phase=6,reference="Phase 5 matoc2.zip")
    print(len(final),"final measurements,",len(paths),"total",target)
