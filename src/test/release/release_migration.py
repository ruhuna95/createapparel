"""Launch the retail upgrade regression with installed NeoForge server libraries."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import time

parser = argparse.ArgumentParser()
parser.add_argument("--accept-eula", action="store_true", required=True)
parser.add_argument("--numismatics", type=Path)
parser.add_argument("--installation", type=Path, required=True)
args = parser.parse_args()
root = Path(__file__).resolve().parents[3]
launch = json.loads((root / "build/production-tests/launch-input.json").read_text(encoding="utf-8"))
legacy = root / "build/libs/createapparel-1.21.1-neoforge-0.1.1.jar"
if hashlib.sha256(legacy.read_bytes()).hexdigest() != "da0efbdf55851563fc06747a9191d163f3c9daf5439609ab558e431e189011e1":
    raise RuntimeError("Expected the released 1.21.1 v0.1.1 JAR")
run = root / "run/retail-migration" / str(time.time_ns())
print(run, flush=True)
libraries = args.installation.resolve() / "s/libraries"
arguments = (libraries / "net/neoforged/neoforge" / launch["neoforge"] / "win_args.txt").read_text()
arguments = arguments.replace("libraries/", libraries.as_posix() + "/").replace("Directory=libraries", "Directory=" + libraries.as_posix())
previous = None
for stage in ("legacy", "upgrade", "restart"):
    directory = run / stage
    mods = directory / "mods"
    mods.mkdir(parents=True)
    for jar in [*launch["mods"], legacy if previous is None else launch["jar"],
                root / "build/production-tests/apparel-migration-probe-0.2.0.jar"]:
        shutil.copy2(jar, mods)
    if args.numismatics:
        shutil.copy2(args.numismatics, mods)
    if previous:
        for folder in ("world", "config"):
            shutil.copytree(previous / folder, directory / folder)
    (directory / "migration-test-only").touch()
    (directory / "server.args").write_text(arguments, encoding="utf-8")
    (directory / "eula.txt").write_text("eula=true\n")
    (directory / "server.properties").write_text(
        'server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\ngenerate-structures=false\n'
        'level-type=minecraft:flat\nview-distance=2\nsimulation-distance=2\nlevel-seed=259\n'
        'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1}],"biome":"minecraft:plains"}\n')
    with (directory / "server.log").open("wb") as log:
        result = subprocess.run([launch["java"], "-Xmx2G", "-Dapparel.migration.stage=" + stage,
                                 "@server.args", "--nogui"], cwd=directory, stdout=log,
                                stderr=subprocess.STDOUT, timeout=180)
    text = (directory / "server.log").read_text(errors="replace")
    if result.returncode or "MIGRATION_OK " + stage not in text or "MIGRATION_FAILED" in text:
        raise RuntimeError(str(directory / "server.log"))
    config = directory / "config/createapparel-common.toml"
    settings = config.read_text(encoding="utf-8")
    overrides = {"photographyBaseEmeralds = 20": "photographyBaseEmeralds = 23",
                 "maxActiveCitizensPerDimension = 80": "maxActiveCitizensPerDimension = 73"}
    if stage == "legacy":
        for default, override in overrides.items():
            settings = settings.replace(default, override)
        config.write_text(settings, encoding="utf-8")
    if not all(value in settings for value in overrides.values()):
        raise RuntimeError(f"Lost custom settings in {config}")
    print(stage, "passed", flush=True)
    previous = directory
