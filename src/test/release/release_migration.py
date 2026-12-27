"""Run the two distribution JARs in isolated copies of an installed Forge test server."""
import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import time


ROOT = Path(__file__).resolve().parents[3]
LIBS = ROOT / "build/libs"
LEGACY = LIBS / "createapparel-1.20.1-forge-0.1.1.jar"
CURRENT = LIBS / "createapparel-1.20.1-forge-0.2.0.jar"
TESTS = LIBS / "apparel-release-tests-0.2.0.jar"
SHA256 = "001d857f1c6bb333d4ed19c2b9090c6240da05a8203174585c7b4a4a2c306d93"
FORGE = Path("libraries/net/minecraftforge/forge/1.20.1-47.4.10/win_args.txt")


def prepare(server, folder, jar):
    folder.mkdir()
    shutil.copytree(server / "libraries", folder / "libraries")
    shutil.copyfile(server / "eula.txt", folder / "eula.txt")
    (folder / "migration-test-only").touch()
    (folder / "server.properties").write_text(
        "level-type=minecraft:flat\nlevel-seed=2591\nserver-port=0\nserver-ip=127.0.0.1\n"
        'generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},'
        '{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}]}\n'
        "view-distance=4\nsimulation-distance=4\nonline-mode=false\nspawn-protection=0\n", encoding="ascii")
    mods = folder / "mods"
    mods.mkdir()
    for pattern in ("create-1.20.1-6.0.8-289-slim", "flywheel-forge-1.20.1-1.0.5",
                    "mixinextras-forge-0.4.1", "Ponder-Forge-1.20.1-1.0.91", "Registrate-MC1.20-1.3.3"):
        shutil.copy2(server / "mods" / (pattern + ".jar"), mods)
    for artifact in (jar, TESTS):
        shutil.copy2(artifact, mods)


def launch(folder, stage, name):
    log = folder.parent / (name + ".log")
    with log.open("xb") as out:
        result = subprocess.run(["java", "-Xmx3G", "-Dapparel.releaseMigration=" + stage,
                                 "@" + str(FORGE), "nogui"], cwd=folder, stdin=subprocess.DEVNULL,
                                stdout=out, stderr=subprocess.STDOUT, timeout=300)
    text = log.read_text(encoding="utf8", errors="replace")
    lines = [line.split("MIGRATION_", 1)[1] for line in text.splitlines() if "MIGRATION_" in line]
    print(name, *lines, sep="\n", flush=True)
    if (result.returncode or "MIGRATION_OK " + stage not in text or "MIGRATION_FAILED" in text
            or "All dimensions are saved" not in text):
        raise RuntimeError(f"Check server log {log}")
    states = [line.split(" purchased=", 1)[1] for line in lines if line.startswith("STATE ")]
    sale = next((line.split(" stage=")[0] for line in lines if line.startswith("SALE ")), None)
    return states, sale


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("server", type=Path, help="Installed Forge 47.4.10 QA server with accepted EULA and Create")
    args = parser.parse_args()
    if not (args.server / FORGE).is_file() or "eula=true" not in (args.server / "eula.txt").read_text():
        parser.error("An initialized Forge QA server is required")
    if hashlib.sha256(LEGACY.read_bytes()).hexdigest() != SHA256:
        parser.error("Expected the published Forge 0.1.1 artifact")
    root = ROOT / "run/commerce" / f"release-{time.time_ns()}"
    root.mkdir(parents=True)
    print(root, flush=True)
    for jar in (LEGACY, CURRENT, TESTS):
        print(jar.name, hashlib.sha256(jar.read_bytes()).hexdigest(), flush=True)
    legacy, upgrade = root / "legacy", root / "upgrade"
    prepare(args.server, legacy, LEGACY)
    before, _ = launch(legacy, "legacy", "legacy")
    prepare(args.server, upgrade, CURRENT)
    shutil.copytree(legacy / "world", upgrade / "world")
    after, receipt = launch(upgrade, "upgrade", "upgrade")
    if len(before) != 1 or len(after) != 2 or before[0] != after[0] or not receipt:
        raise RuntimeError("Changed outfit or inventory during migration")
    for n in (1, 2):
        if launch(upgrade, "restart", f"restart{n}") != ([after[1]], receipt):
            raise RuntimeError("Changed receipt or registration")
    print("RELEASE_MIGRATION_OK", flush=True)


if __name__ == "__main__":
    main()
