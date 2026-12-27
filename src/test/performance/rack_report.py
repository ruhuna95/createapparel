"""Collect paired display measurements and archive them outside build/."""
import argparse
import json
import re
import subprocess
import zipfile
from pathlib import Path
from statistics import median

from flex_report import write, REFERENCE
from rack import CASES, MODES, VARIANTS
from summary import RAW, ROOT, row, stats


def collect(batch):
    for trial in range(1, 4):
        for variant in VARIANTS:
            for mode in MODES:
                folder = RAW / f"{batch}-{variant}-{trial}" / f"{mode}-720-200-30-1000"
                for case in CASES:
                    path = folder / (case + "-1.json")
                    if not path.exists():
                        continue
                    data = json.loads(path.read_text(encoding="utf8"))
                    entry = dict(case=case, trial=trial, variant=variant, kind=mode, **row(path))
                    if (data["actualHeight"] != 720 or data["warmup"] < 200 or data["droppedItems"]
                            or entry["seconds"] < 30 or entry["frames"] < 1000 or data["mode"] != mode):
                        raise ValueError(path)
                    entry["packages"] = data.get("packages", -1)
                    if case.startswith("D") and entry["packages"] != 0:
                        raise ValueError("Display scene must be free of packages " + str(path))
                    entry["allocKiBFrame"] = data["allocated"] / 1024 / entry["frames"]
                    if mode == "profile":
                        if case == "DR_128":
                            if not data["sectionNs"] or not data["rackBlockNs"]:
                                raise ValueError(path)
                            entry["sections"] = len(data["sectionNs"])
                            entry["vertexBytes"] = data["rackBlockBytes"]
                            entry.update(stats(data["sectionNs"], "section"))
                            entry.update(stats(data["rackBlockNs"], "rackBlock"))
                        if case == "DR_1_tag_sale" and entry.get("priceDraw.calls", 0) < .95:
                            raise ValueError(path)
                        if case == "DR_128_sale" and entry["saleSample.calls"] != (256 if variant == "before" else 128):
                            raise ValueError(path)
                        if variant == "after" and entry.get("rackBare.calls"):
                            raise ValueError(path)
                    yield path, entry


def compare(rows):
    for case in CASES:
        for mode in MODES:
            group = [r for r in rows if r["case"] == case and r["kind"] == mode]
            base = {r["trial"]: r for r in group if r["variant"] == "before"}
            for variant in VARIANTS:
                selected = [r for r in group if r["variant"] == variant]
                if not selected:
                    continue
                entry = dict(case=case, kind=mode, variant=variant, n=len(selected))
                for key in selected[0]:
                    if key != "trial" and isinstance(selected[0][key], (float, int)):
                        entry[key] = median(r.get(key, 0) for r in selected)
                if variant == "after":
                    for metric in ("ftAvg", "ft95", "ft99", "ClothingRackRenderer.ms", "WallHangerRenderer.ms"):
                        delta = [100 * (1 - r[metric] / base[r["trial"]][metric]) for r in selected
                                 if metric in r and base.get(r["trial"], {}).get(metric)]
                        if delta:
                            entry[metric + "SavedPct"] = median(delta)
                            entry[metric + "MinSavedPct"] = min(delta)
                yield entry


def archive(dest, batch, files, csvs, qa):
    tmp = dest / (batch + ".tmp")
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("reference.txt", REFERENCE + "\nPhase 1 flex2.zip\n")
        z.writestr("production.diff", subprocess.check_output(["git", "diff", REFERENCE, "--", "src/main/java"], cwd=ROOT))
        for name in subprocess.check_output(["git", "ls-files", "--others", "--exclude-standard",
                                             "src/main/java"], cwd=ROOT, text=True).splitlines():
            z.write(ROOT / name, name)
        for p in [*ROOT.glob("src/test/performance/**/*"), ROOT / "src/test/citizen-gauge-tests.gradle",
                  ROOT / "src/test/README.md", *ROOT.glob("src/test/**/ClothingRackRendererStateTest.java"),
                  *ROOT.glob("src/test/gauge/**/GaugeClientTestLauncher.java"), *ROOT.glob("src/test/gauge/**/GaugeTestSelection.java")]:
            if p.is_file() and p.suffix in (".md", ".java", ".gradle", ".json", ".py"):
                z.write(p, p.relative_to(ROOT))
        for p in csvs:
            z.write(p, p.name)
        for p in (ROOT / "run/performance/client/config").glob("createapparel-*.toml"):
            z.write(p, "environment/" + p.name)
        for name in qa:
            if not re.fullmatch("rack[a-zA-Z0-9_-]+", name):
                raise ValueError(name)
            extra = list((RAW / name).glob("*/*.json"))
            if not extra:
                raise ValueError(name)
            files.extend(extra)
        for p in files:
            for f in (p, p.with_suffix(".png")):
                z.write(f, f.relative_to(RAW))
    with zipfile.ZipFile(tmp) as z:
        if z.testzip() or any(z.read(p.relative_to(RAW).as_posix()) != p.read_bytes() for p in files):
            raise ValueError("Archive verification failed")
    tmp.replace(dest / (batch + ".zip"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--batch", required=True)
    parser.add_argument("--archive", action="store_true")
    parser.add_argument("--qa", nargs="*", default=[])
    opts = parser.parse_args()
    if not re.fullmatch("rack[a-zA-Z0-9_-]+", opts.batch):
        parser.error("Use a new rack batch")
    measurements = list(collect(opts.batch))
    if not measurements or opts.archive and len(measurements) != 3 * len(VARIANTS) * len(CASES) * len(MODES):
        parser.error("Incomplete comparison")
    paths, records = zip(*measurements)
    output = ROOT / ("docs-private/ai-context/performance/v0.2.0" if opts.archive else "build/performance/phase2")
    output.mkdir(parents=True, exist_ok=True)
    csvs = [output / (opts.batch + suffix) for suffix in (".csv", "-medians.csv")]
    write(csvs[0], records)
    write(csvs[1], list(compare(records)))
    if opts.archive:
        archive(output, opts.batch, list(paths), csvs, opts.qa)
    print(len(records), "windows", output)
