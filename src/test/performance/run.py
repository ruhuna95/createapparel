"""Run named suites serially from the project root (Python 3.12, Windows)."""
import argparse
import json
import re
import shutil
import subprocess
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OUTPUT = ROOT / "build/performance/phase0"
SUITES = {}


def suite(key, names, major="", height=720, numismatics=False):
    SUITES[key] = (names.split(), major.split(), height, numismatics)


suite("A", "A", "A")
suite("A-profile", "A", "A")
suite("B", "C000 C100 CA01F CA03 CG06 L0 L1 L2 L3 C050 C250 C500 C1000 N000 N050 N100 N250 N500 N1000 CA01 CA02 CA04 CA05 CA06 CA07 CA08 CA09 CA10 CG01 CG02 CG03 CG04 CG05 CG07 CG08 CG09 CG10", "C100 C500 CA03")
suite("B-profile", "C100 CA01F CA03 CA04 CA05 CA06 CA09 CA10 CG02 CG03 CG04 CG05 CG06 CG07 CG08 CG09 CG10 L0 L1 L2 L3")
suite("B-hd", "C000 C100 CA03", height=1080)
suite("C", "M01 M02 M03 M04 M05 M06 M07 M08 M09 M10 M11 M12 M13 M14 ML M02P M04P M09P MD20 MD45 MD60 MD90 MD160 MD320 MT1 MT2 MT3 MT4 MT5 MT6 MT7 MT8", "M02 M04 M10")
suite("C-profile", "M01 M02 M03 M04 M05 M06 M07 M08 M09 M10 M11 M12 M13 ML M02P M04P M09P MD20 MD45 MD60 MD90 MD160 MD320 MT6 MT7 MT8")
suite("C-detail-profile", "MVPP MVPWalkP MD45P MD60P M05P MLP MVD")
suite("C-hd", "M02 M04 M10", height=1080)
suite("D", "DM_0 DM_32 DM_128 DR_0 DR_32 DR_128 DH_0 DH_32 DH_128 DX_32 DX_128 DM_32_empty DM_32_pose DM_32_mix DM_32_color DM_32_layer DR_32_max DR_32_empty DH_32_empty DM_32_sale DR_32_sale DM_128_sale DR_128_sale", "DX_128")
suite("D-profile", "DM_32 DM_128 DR_32 DR_128 DH_32 DH_128 DX_32 DX_128 DM_32_layer DM_32_sale DR_32_sale")
suite("D-hd", "DX_128", height=1080)
suite("E", "V0 V50 V100 V250 V500 V1000 I100 K100 S01 S02 S03 S04 S05 S06 Q1 Q5 Q10 Q25 Q50 TX", "V100 V500 S06 Q50")
suite("E-profile", "V0 V50 V100 V250 V500 V1000 I100 K100 S01 S02 S03 S04 S05 S06 Q1 Q5 Q10 Q25 Q50 TX")
suite("E-coins-profile", "S01 S06 Q50 TX", numismatics=True)
suite("E-actions-profile", "TBUY TWAIT TSAVE")
suite("E-route-profile", "ROUTE")
suite("F", "W01 W02 W03 W04 W05 W06 W07 W08", "W06")
suite("F-profile", "W02 W03 W04 W05 W06 W07 W08")
suite("F-hd", "W06", height=1080)
suite("F-shop", "SHOP", numismatics=True)
suite("repeat", "A C100 CA03 C500 DX_128 W06")
suite("E-counters-profile", "V0 V1000 S06 Q50 TBUY TWAIT TSAVE")
suite("network-counters-profile", "DM_32_sale DR_32_sale W06")
suite("check-profile", "C100 CA03 M02 M10 M07 DR_32_sale DM_32_sale DX_32 W06")
suite("E-check-profile", "V100 S01 S06 Q50 TX")


def validate(path, server, args):
    result = json.loads(path.read_text(encoding="utf8"))
    if result["id"] != path.stem or not result["ticksNs"]:
        raise ValueError(path)
    if server:
        duration = result["wallNs"]
        enough = len(result["ticksNs"]) >= args.seconds * 20
    else:
        duration = sum(result["framesNs"])
        enough = len(result["framesNs"]) >= args.frames and result.get("warmup", 200) >= args.warmup
    if duration < args.seconds * 10**9 or not enough:
        raise ValueError(f"Incomplete measurement in {path}")


def execute(key, args):
    names, major, height, coins = SUITES[key]
    server = key.startswith("E")
    mode = "profile" if key.endswith("profile") else "performance"
    batch = args.batch + ("-coins" if coins else "")
    if "counters" in key:
        batch += "-counters"
    if key == "repeat":
        batch = "additional" if args.batch == "base" else args.batch + "-extra"
    folder = OUTPUT / batch / (f"server-{mode}-{args.warmup}-{args.seconds}" if server
                               else f"{mode}-{height}-{args.warmup}-{args.seconds}-{args.frames}")
    expected = [folder / f"{name}-{r}.json" for name in names for r in range(1, 4 if name in major else 2)]
    for path in expected:
        if path.is_file():
            validate(path, server, args)
    if all(p.is_file() for p in expected):
        print("Verified previous output", key, flush=True)
        return
    if not args.suites:
        if coins and not (ROOT / "run/commerce/dependencies/numismatics-1.1.0.jar").is_file():
            print("Skipped optional suite without Numismatics", key, flush=True)
            return
        if key == "F-shop" and not (ROOT / "run/client1/saves/shop/level.dat").is_file():
            print("Skipped optional suite without shop world", key, flush=True)
            return
    folder.mkdir(exist_ok=True, parents=True)
    flags = ["runGaugeTestServer" if server else "runGaugeTestClient", "--offline", "--console=plain",
             "-PjeiEnabled=false", "-Pphase0="+",".join(names), "-Pbench_mode="+mode,
             f"-Pbench_batch={batch}", f"-Pbench_height={height}", f"-Pbench_seconds={args.seconds}",
             f"-Pbench_warmup={args.warmup}", f"-Pbench_frames={args.frames}"]
    if getattr(args, "embeddium", False):
        flags.append("-PgaugeEmbeddium=true")
    if hasattr(args, "flex"):
        flags.append("-Pbench_flex=" + args.flex)
    if major:
        flags.extend(["-Pbench_major="+",".join(major), "-Pbench_repeat=3"])
    if not server:
        flags.append("-Pbench_shot=true")
    if "counters" in key:
        flags.append("-Pbench_counters=true")
    if coins:
        flags.append("-PnumismaticsEnabled=true")
    if key == "F-shop":
        copy = f"phase0-shop-{time.time_ns()}"
        shutil.copytree(ROOT / "run/client1/saves/shop", ROOT / "run/performance/client/saves" / copy,
                        ignore=shutil.ignore_patterns("session.lock"))
        flags.append("-Pbench_world="+copy)
    log = folder / f"{key}-{time.time_ns()}.log"
    print(time.ctime(), key, log, flush=True)
    with log.open("wb") as stream:
        subprocess.run([str(ROOT / "gradlew.bat"), *flags], cwd=ROOT, stdout=stream, stderr=subprocess.STDOUT, check=True)
    for path in expected:
        validate(path, server, args)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("suites", nargs="*", help="Space-separated suites, default all")
    parser.add_argument("--batch", default="base")
    parser.add_argument("--seconds", type=int, default=30)
    parser.add_argument("--frames", type=int, default=1000)
    parser.add_argument("--warmup", type=int, default=200)
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9_-]+", args.batch) or min(args.seconds, args.frames, args.warmup)<1:
        parser.error("Check batch and duration")
    for key in args.suites or [key for key in SUITES if "check" not in key]:
        execute(key, args)
