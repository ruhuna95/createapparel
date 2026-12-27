"""Compile the original production tree with the same performance-mode fixtures as the release."""
import io
import subprocess
import zipfile
from pathlib import Path

REVISION = "e177324219103154f7f12d740e19361d05d16d57"


def sources(dest):
    original = zipfile.ZipFile(io.BytesIO(subprocess.check_output([
        "git", "archive", "--format=zip", REVISION, "src/main/java", "src/test/gauge/java"])))
    for folder,target in (("gauge/java","client"), ("performance/client","client"), ("performance/java","main")):
        root=Path("src/test")/folder
        for file in root.rglob("*.java"):
            if file.stem in ("Stability","MannequinChecks","RackChecks","RackGeometryChecks","FarSuit"):
                continue
            code=file.read_text(encoding="utf8")
            if file.stem in ("CitizenRenderClientChecks","RenderReferenceChecks"):
                code=original.read(file.as_posix()).decode("utf8")
            if file.stem in ("Baseline","Scene","Fixtures","Probe"):
                code=code.replace("""                com.rexhub.createapparel.client.renderer.RackGeometryChecks.cost(Minecraft.getInstance(),
                        Fixtures.racks.stream().map(r -> r.getBlockPos()).toList(), result);""","")
                code="\n".join(line for line in code.splitlines()
                    if not any(skip in line for skip in ("Stability.","MannequinChecks.","RackChecks.","FarSuit.")))+"\n"
            if file.stem=="Trace":
                code=code.replace("FlexibleGeometryCache.class",'Class.forName("com.rexhub.createapparel.client.garment.FlexibleGeometryCache")')
            output=dest/target/file.relative_to(root)
            output.parent.mkdir(exist_ok=True,parents=True)
            output.write_text(code,encoding="utf8")
    return {Path(file):original.read(file).decode("utf8") for file in original.namelist()
            if file.startswith("src/main/java/") and file.endswith(".java")}
