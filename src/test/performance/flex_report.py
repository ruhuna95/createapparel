"""Summarize paired test JVMs. Preserve the original baseline and its archive."""
import argparse
import csv
import json
import re
import subprocess
import zipfile
from pathlib import Path
from statistics import median

from flex import CASES, MODES
from summary import RAW, ROOT, row, stats

REFERENCE = "e177324219103154f7f12d740e19361d05d16d57"
VARIANTS = ("off", "mesh", "on")


def measure(path, variant, number):
    result = row(path)
    raw = json.loads(path.read_text(encoding="utf8"))
    frames = len(raw["framesNs"])
    if raw["droppedItems"]:
        raise ValueError(f"Unexpected dropped items in {path}")
    if result["seconds"] < 30 or frames < 1000 or raw["warmup"] < 200 or raw["actualHeight"] != 720:
        raise ValueError(path)
    data = dict(case=raw["id"].split("-")[0], variant=variant, trial=number,
                kind=raw["mode"], drops=raw["droppedItems"], **result)
    if raw["mode"] == "profile":
        data.update(raw["flexCache"])
        counts = {k: v[0] for k, v in raw["count"].items()}
        for view, prefix in [("Main", ""), ("Mirror", "reflection.")]:
            name = "flex" + view
            calls = raw["timers"].get(prefix + "flexible", [0])[0]
            hits, misses = (counts.get(name + stat, 0) for stat in ("Hit", "Miss"))
            if calls and variant != "off":
                data[name + "HitPct"] = 100 * hits / calls
                data[name + "Hits"] = hits
                data[name + "Misses"] = misses
                data[name + "Bypass"] = calls - hits - misses
                corners = counts.get(name + "Corners", 0)
                if corners:
                    data[name + "DuplicatePct"] = 100 * (1 - counts[name + "Unique"] / corners)
        data.update(stats(raw["publicationNs"], "publish"))
        data["passRate"] = counts.get("pass1", 0) / frames
        data["flexTotal"] = sum(data.get(label + "flexible.ms", 0) for label in ("", "reflection."))
    return data


def write(path, rows):
    with path.open("w", encoding="utf8", newline="") as out:
        writer = csv.DictWriter(out, list(dict.fromkeys(k for r in rows for k in r)))
        writer.writeheader()
        writer.writerows(rows)


def collect(batch):
    files, rows = [], []
    for number in (1, 2, 3):
        for mode in MODES:
            for variant in VARIANTS:
                folder = RAW / f"{batch}-{variant}-{number}" / f"{mode}-720-200-30-1000"
                for case in CASES:
                    path = folder / (case + "-1.json")
                    if path.is_file():
                        files.append(path)
                        rows.append(measure(path, variant, number))
    return files, rows


def compare(rows):
    for case in CASES:
        for mode in MODES:
            group = [r for r in rows if r["case"] == case and r["kind"] == mode]
            for variant in VARIANTS:
                selected = [r for r in group if r["variant"] == variant]
                if not selected:
                    continue
                data = dict(case=case, mode=mode, variant=variant, n=len(selected))
                for field in ("fps", "ftAvg", "ft95", "ft99", "low1", "allocMiBs", "gc", "gcMs",
                              "peakMiB", "flexible.ms", "reflection.flexible.ms", "flexTotal",
                              "flexCompute.ms", "flexSubmit.ms", "flexMainHitPct", "flexMirrorHitPct",
                              "flexMainDuplicatePct", "floatBytes", "indexBytes", "positions", "parts",
                              "publishAvg", "publish95", "publish99", "pubHz", "passRate", "reflected"):
                    values = [r[field] for r in selected if field in r]
                    if values:
                        data[field] = round(median(values), 6)
                base = {r["trial"]: r for r in group if r["variant"] == "off"}
                for field in ("ftAvg", "ft95", "ft99", "flexTotal"):
                    changes = [100 * (1 - r[field] / base[r["trial"]][field]) for r in selected
                               if r["trial"] in base and field in r and base[r["trial"]].get(field)]
                    if changes:
                        data[field + "SavedPct"] = round(median(changes), 4)
                        data[field + "WorstPct"] = round(min(changes), 4)
                yield data


def archive(batch, files, rows, dest):
    if len(files) != len(CASES) * len(VARIANTS) * len(MODES) * 3:
        raise ValueError("Incomplete comparison")
    inputs = [*Path(__file__).parent.rglob("*"), ROOT / "src/test/citizen-gauge-tests.gradle",
              ROOT / "src/test/README.md", *ROOT.glob("src/test/**/FlexibleGeometryCacheTest.java")]
    for name in ("GaugeClientTestLauncher", "GaugeTestSelection"):
        inputs.extend(ROOT.glob(f"src/test/gauge/**/{name}.java"))
    diff = subprocess.check_output(["git", "diff", REFERENCE, "--", "src/main/java"], cwd=ROOT)
    for name in subprocess.check_output(["git", "ls-files", "--others", "--exclude-standard",
                                         "src/main/java"], cwd=ROOT, text=True).splitlines():
        inputs.append(ROOT / name)
    tmp = dest / (batch + ".tmp")
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("reference.txt", REFERENCE + "\n")
        z.writestr("production.diff", diff)
        for p in inputs:
            if p.is_file() and p.suffix in (".java", ".gradle", ".py", ".md", ".json"):
                z.write(p, p.resolve().relative_to(ROOT))
        for p in files:
            z.write(p, p.relative_to(RAW))
            z.write(p.with_suffix(".png"), p.with_suffix(".png").relative_to(RAW))
        for p in (RAW / "flexqa-verify-1").glob("*/*.json"):
            z.write(p, p.relative_to(RAW))
        for p in (ROOT / "run/performance/client/config").glob("createapparel-*.toml"):
            z.write(p, "environment/" + p.name)
        for p in (dest / (batch + ".csv"), dest / (batch + "-medians.csv")):
            z.write(p, p.name)
    with zipfile.ZipFile(tmp) as z:
        if z.testzip() or any(z.read(p.relative_to(RAW).as_posix()) != p.read_bytes() for p in files):
            raise ValueError("Archive verification failed")
    tmp.replace(dest / (batch + ".zip"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--batch", default="flex1")
    parser.add_argument("--archive", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch(r"flex[a-zA-Z0-9_-]+", args.batch):
        parser.error("Use a separate flex batch")
    paths, rows = collect(args.batch)
    dest = ROOT / ("docs-private/ai-context/performance/v0.2.0" if args.archive else "build/performance/phase1")
    dest.mkdir(exist_ok=True, parents=True)
    write(dest / (args.batch + ".csv"), rows)
    write(dest / (args.batch + "-medians.csv"), list(compare(rows)))
    if args.archive:
        archive(args.batch, paths, rows, dest)
    print(len(rows), "windows", dest)
