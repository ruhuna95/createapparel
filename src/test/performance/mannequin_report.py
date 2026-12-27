"""Aggregate Mannequin comparisons. Keep performance, probes and cold runs separate."""
import argparse
import json
import re
from statistics import mean

from flex_report import write
from material_report import archive, collect, compare
from summary import ROOT
from support_report import enrich

CASES = "DM_32 DM_128 DM_32_layer DM_128_layer DM_32_pose_layer DM_128_pose_layer W06 W08".split()


def verify(record, data, final):
    name=record["case"]
    frames=record["frames"]
    if final:
        expected={"W08":500,"W06":100}.get(name,0)
        if record["loaded"]!=expected or frames<180 or record["seconds"]<15:
            raise ValueError(data["id"])
        if expected and not data.get("publicationNs"):
            raise ValueError("No mirror publications "+name)
    for key,value in data.get("materials",{}).items():
        if key.startswith(("stand.","reflectedStand.")):
            record[key.replace("Ns","Ms")]=value/frames/(1e6 if key.endswith("Ns") else 1)
    if record["kind"]=="profile":
        for key,index in (("stand",0),("reflectedStand",3)):
            if abs(record[key+".citizens"]-record["display"+str(index)])>.001:
                raise ValueError("Missing draw attribution "+name)
        if name.startswith("DM_") and record["display0"]!=int(name.split("_")[1]):
            raise ValueError("Unexpected count "+name)
        if record.get("n.shapeBytes",0)>8*1024*1024 or record.get("n.shapes",0)>32:
            raise ValueError("Shape budget "+name)
        if record["variant"]=="manfinal":
            if name in ("DM_128_layer","DM_128_pose_layer","DM_32_layer","DM_32_pose_layer"):
                if record.get("n.shapeReplay",0)!=record["display0"]:
                    raise ValueError("Warm replay "+name)
            if name.startswith("DM_1_near_") or name=="DM_1_mirror_layer":
                if record["stand.pageRequests"] or record.get("shapeSend.ms"):
                    raise ValueError("Close display "+name)
            if name=="DM_1_mirror_layer" and not record.get("reflection.shapeSend.ms"):
                raise ValueError("No independent mirror replay")
            if name=="DM_128_cold_pressure_layer":
                if not 0<record.get("n.shapeReplay",0)<record["display0"]:
                    raise ValueError("Pressure fallback")
        if "_cold_" in name:
            times=data["framesNs"]
            record.update(firstMs=times[0]/1e6,first20Ms=mean(times[:20])/1e6,last60Ms=mean(times[-60:])/1e6)
        if "passengerTravel" in data:
            record["passengerTravel"]=data["passengerTravel"]
        if "standChecks" in data:
            record["checks"]=" ".join(data["standChecks"])


if __name__ == "__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--prefix",default="matdm")
    parser.add_argument("--archive",action="store_true")
    args=parser.parse_args()
    prefix=args.prefix
    if not re.fullmatch("matdm[a-zA-Z0-9_]*",prefix):
        parser.error("Use a new matdm prefix")
    target=ROOT/("docs-private/ai-context/performance/v0.2.0" if args.archive else "build/performance/phase7")
    target.mkdir(parents=True,exist_ok=True)
    batch=prefix+"2"
    if args.archive and any(target.glob(batch+"*")):
        parser.error("Use a new archive prefix")
    paths, csvs, final = [], [], []
    def emit(suffix, rows):
        if rows:
            csvs.append(target/(batch+suffix+".csv"))
            write(csvs[-1],rows)
    for suffix in ("try","tryemb","split","splitemb","send","sendemb","qa","qaemb","diag","diagemb","2","2emb"):
        env="embeddium" if suffix.endswith("emb") else "standard"
        essential=suffix in ("2","2emb")
        rows, detail=[], []
        for path, record, lods in collect(prefix+suffix,env,False):
            data=json.loads(path.read_text(encoding="utf8"))
            if ("embeddium" in str(data["mods"]).lower()) != (env=="embeddium"):
                raise ValueError(path)
            enrich(record,data)
            verify(record,data,essential)
            paths.append(path)
            rows.append(record)
            detail.extend(lods)
        if not rows and args.archive and not suffix.startswith('try'):
            parser.error("Missing "+suffix)
        if suffix in ("diag","diagemb"):
            before={r["case"]:r for r in rows if r["variant"]=="base6"}
            for r in rows:
                if r["variant"]=="manfinal" and r["case"].startswith("DM_"):
                    if abs(r["stand.vertices"]-before[r["case"]]["stand.vertices"])>.001:
                        raise ValueError("Changed vertex count "+r["case"])
        if essential:
            final.extend(rows)
        else:
            emit("-"+suffix,rows)
            emit("-"+suffix+"-lod",detail)
    if args.archive:
        expected={(e,c,v,n) for e in ("standard","embeddium") for c in CASES for v in ("base6","manfinal") for n in (1,2,3)}
        actual={(r["env"],r["case"],r["variant"],r["trial"]) for r in final if r["kind"]=="performance"}
        if actual!=expected or len(final)!=len(expected):
            parser.error("Incomplete final comparison")
    emit("",final)
    emit("-medians",list(compare(final,"base6","manfinal")))
    if args.archive:
        archive(target,batch,paths,csvs,phase=7,reference="Phase 6 matsup2.zip")
    print(len(final),"final measurements,",len(paths),"total",target)
