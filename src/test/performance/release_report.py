"""Verify the final paired Minecraft runs, LOD0 experiments and stability samples."""
import argparse
import json
import re
import zipfile
from statistics import median

from flex_report import write
from material_report import archive, collect, compare
from summary import ROOT

CASES="A C100 C500 CQ0 CA03 CG06 DM_128_layer DR_128 DX_128 W06 W08 W08_wall".split()
PILOT="CQ0layer CQ0mix CQ0 W06 W08".split()
QUALITY="CQ0layerFixed CQ0mixFixed CA03 CFIT CROSS MVD Mreload".split()


def prefix_metrics(record,data):
    window=[]
    total=0
    for elapsed in data["framesNs"]:
        window.append(elapsed)
        total+=elapsed
        if total>=15_000_000_000:
            break
    if total<15_000_000_000 or len(data["framesNs"])<180:
        raise ValueError("Incomplete final pair")
    record["first15Fps"]=1e9*len(window)/total
    record["first15Frames"]=len(window)


def verify_case(row,data):
    case=row["case"]
    count={"C500":500,"W08":500,"W08_wall":500,"W06":100}.get(case,100 if case.startswith("C") else 0)
    if row["loaded"]!=count or row["warmup"]!=200:
        raise ValueError("Unexpected fixture "+data["id"])
    if case in ("W06","W08"):
        if not data.get("publicationNs") or not row["reflected"] or not row.get("shop.paid"):
            raise ValueError("Inactive mall "+data["id"])
    if case.startswith("W") and row["display0"]!=(32 if case=="W06" else 128):
        raise ValueError("Changed display count")
    prefix_metrics(row,data)


def report(prefix,save):
    target=ROOT/("docs-private/ai-context/performance/v0.2.0" if save else "build/performance/phase8")
    target.mkdir(parents=True,exist_ok=True)
    batch=prefix+"2"
    if save and any(target.glob(batch+"*")):
        raise ValueError("Use a fresh batch prefix")
    paths,outputs,final,trial,detail,qa,soak,samples=[],[],[],[],[],[],[],[]
    environments={}
    seen=set()
    for suffix in ("try","view","2","soak"):
        for extra,env in (("","standard"),("emb","embeddium")):
            for path,r,lods in collect(prefix+suffix+extra,env,False):
                data=json.loads(path.read_text(encoding="utf8"))
                r["warmup"]=data["warmup"]
                if ("embeddium" in str(data["mods"]).lower())!=bool(extra):
                    raise ValueError("Unexpected mods "+str(path))
                signature=(data["gpu"],tuple(sorted(data["mods"])))
                if environments.setdefault(env,signature)!=signature:
                    raise ValueError("Environment changed "+str(path))
                key=(suffix,env,r["case"],r["variant"],r["trial"],r["kind"])
                if key in seen:
                    raise ValueError("Duplicate "+str(key))
                seen.add(key)
                paths.append(path)
                if suffix=="2":
                    verify_case(r,data)
                    final.append(r)
                if suffix=="try":
                    trial.append(r)
                if suffix=="view":
                    r["pixelPairs"]=data.get("pixelPairs",0)
                    if r["case"].endswith("Fixed") and r["variant"]=="identical" and r["pixelPairs"]!=17:
                        raise ValueError("Missing fixed image checks")
                    if r["case"]=="Mreload" and not data.get("mirrorReload",{}).get("restored"):
                        raise ValueError("Reload or chunk return")
                    qa.append(r)
                if suffix=="soak":
                    series=data["stability"]
                    if r["seconds"]<1800 or len(series)<59 or not data.get("publicationNs") or r["loaded"]!=500:
                        raise ValueError("Incomplete long run")
                    for t in series:
                        samples.append(dict(env=env,**t))
                    for k in ("fps","heap","availableKiB","textures","tiles","shapes"):
                        values=[t[k] for t in series]
                        r.update({k+"First5min":median(values[:10]),k+"Last5min":median(values[-10:]),
                                  k+"Peak":max(values),k+"Min":min(values)})
                    soak.append(r)
                for part in lods:
                    part["suite"]=suffix
                    part["clothingMs"]=part["batchMs"]-sum(part[k+"BatchMs"] for k in ("body","head","hand"))
                    if part["view"]=="main" and part["lod"]==0:
                        for k in ("citizens","clothingMs","garmentDraws","garmentBatches","garmentVertices","requestMs","draws","totalMs"):
                            r["near."+k]=part[k]
                    detail.append(part)
    if save:
        required=set()
        for env in ("standard","embeddium"):
            for name,cases,versions,trials,modes in [
                ("try",PILOT,("base7","identical"),[1],("performance","profile")),
                ("view",QUALITY,("base7","identical"),[1],["profile"]),
                ("2",CASES,("initial","final"),[1,2,3],["performance"]),
                ("soak",["W08"],["final"],[1],["performance"])]:
                required.update((name,env,c,v,n,m) for c in cases for v in versions for n in trials for m in modes)
        if seen!=required:
            raise ValueError(("Batch mismatch",seen^required))
    for suffix,rows in [("",final),("-medians",list(compare(final,"initial","final"))),("-pilot",trial),
                        ("-lod",detail),("-view",qa),("-soak",soak),("-samples",samples)]:
        if rows:
            outputs.append(target/(batch+suffix+".csv"))
            write(outputs[-1],rows)
    if save:
        archive(target,batch,paths,outputs,phase=8,reference="Phase 7 matdm2.zip and original e17732421910")
        with zipfile.ZipFile(target/(batch+".zip")) as z:
            if sum(i.startswith(prefix) and i.endswith(".png") for i in z.namelist())!=len(paths):
                raise ValueError("Missing screenshot")
    print(len(final),"final measurements,",len(paths),"total",target)


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--prefix",default="matnear")
    parser.add_argument("--archive",action="store_true")
    options=parser.parse_args()
    if not re.fullmatch("matnear[a-zA-Z0-9_]*",options.prefix):
        parser.error("Use a fresh matnear prefix")
    report(options.prefix,options.archive)
