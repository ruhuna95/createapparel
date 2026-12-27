"""Archive a completed benchmark batch outside the Gradle build tree."""
import argparse
import csv
import json
import re
import subprocess
import zipfile
from pathlib import Path

from summary import ROOT, RAW, summarize


def archive(batch):
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dest = ROOT / "docs-private/ai-context/performance/v0.2.0"
    dest.mkdir(exist_ok=True, parents=True)
    label = head[:12] if batch == "base" else head[:12] + "-" + batch
    target = dest / (label + ".zip")
    client = ROOT / "run/performance/client"
    config = client / "config"
    extra = "additional" if batch == "base" else batch + "-extra"
    batches = (batch, batch + "-coins", batch + "-counters", extra)
    paths = [p for name in batches for p in sorted((RAW / name).glob("*/*.json"))]
    if not paths:
        raise ValueError("No measurements for " + batch)
    tmp = target.with_suffix(".tmp")
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        for path in paths:
            data = json.loads(path.read_text(encoding="utf8"))
            if data["id"] != path.stem or not data["ticksNs"]:
                raise ValueError(path)
            z.write(path, path.relative_to(RAW))
            shot = path.with_suffix(".png")
            if shot.is_file():
                z.write(shot, shot.relative_to(RAW))
        for path in [*config.glob("createapparel-*.toml"), config / "flywheel-client.toml"]:
            if path.is_file():
                z.write(path, "environment/" + path.name)
        servers = (client / "saves").glob("baseline-*/serverconfig/createapparel-server.toml")
        server = max(servers, key=lambda p: p.stat().st_mtime_ns, default=None)
        if server:
            z.write(server, "environment/" + server.name)
        z.writestr("environment/commit.txt", head + "\n")
        scale = RAW / batch / "gauge-scale.txt"
        if scale.is_file():
            z.write(scale, scale.relative_to(RAW))
        for path in sorted(Path(__file__).parent.rglob("*")):
            if path.suffix in (".java", ".json", ".py", ".gradle"):
                z.write(path, path.resolve().relative_to(ROOT))
        for name in ["citizen-gauge-tests.gradle", "README.md"]:
            z.write(ROOT / "src/test" / name, "src/test/" + name)
        for name in ["GaugeTestSelection.java", "GaugeClientTestLauncher.java"]:
            path = next((ROOT / "src/test/gauge").rglob(name))
            z.write(path, path.relative_to(ROOT))
    with zipfile.ZipFile(tmp) as z:
        if z.testzip() is not None:
            raise ValueError("Invalid archive")
    rows = [r for r in summarize(RAW, RAW / "summary.csv") if r["batch"] in batches]
    if len(rows) != len(paths):
        raise ValueError("Missing summary rows")
    with target.with_suffix(".csv").open("w", newline="", encoding="utf8") as out:
        writer = csv.DictWriter(out, list(dict.fromkeys(k for r in rows for k in r)))
        writer.writeheader()
        writer.writerows(rows)
    tmp.replace(target)
    print(target, len(rows), "windows")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--batch", default="base")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9_-]+", args.batch):
        parser.error("Invalid batch")
    archive(args.batch)
