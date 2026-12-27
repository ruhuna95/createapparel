"""Prepare isolated performance sources for ForgeGradle."""
import subprocess
import sys
import zipfile
from pathlib import Path

root = Path("src/main/java")
dest = Path(sys.argv[1])
reference = dest.parent.resolve().relative_to(Path.cwd()) / "phase1"
changed = ("client/garment/ClientGarmentAssets.java", "client/renderer/CommonGarmentRenderer.java")
baseline = [root / "com/rexhub/createapparel" / name for name in changed]
if sys.argv[4] == "rack_before":
    with zipfile.ZipFile("docs-private/ai-context/performance/v0.2.0/flex2.zip") as archive:
        revision = archive.read("reference.txt").decode().strip()
        if not revision.startswith("e17732421910"):
            raise ValueError(revision)
        for path in baseline:
            original = reference / path
            original.parent.mkdir(parents=True, exist_ok=True)
            original.write_bytes(subprocess.check_output(["git", "show", revision + ":" + path.as_posix()]))
        subprocess.run(["git", "apply", "--directory=" + reference.as_posix(),
                        *["--include=" + (reference / p).as_posix() for p in baseline]],
                       input=archive.read("production.diff"), check=True)
        if "FlexibleGeometryCache" not in (reference / baseline[1]).read_text(encoding="utf8"):
            raise ValueError("Missing Phase 1 renderer")

variant = sys.argv[4]
material = variant.startswith("material_")
manBase = variant in ("material_base6","material_manparts","material_manpage")
man = manBase or variant.startswith("material_man") or variant in ("material_base7","material_identical","material_final")
restore = manBase or variant in ("vertex_before", "vertex_split", "material_before", "material_base5")
if restore:
    reference = reference.parent / ("phase3" if material else "phase2")
    with zipfile.ZipFile("docs-private/ai-context/performance/v0.2.0/" + ("matsup2.zip" if manBase else "matoc2.zip" if variant == "material_base5" else "vert2.zip" if material else "rack2.zip")) as archive:
        revision = archive.read("reference.txt").decode().splitlines()[0]
        diff = archive.read("production.diff")
        baseline = {Path(line.split()[2][2:]) for line in diff.decode().splitlines()
                    if line.startswith("diff --git a/src/main/java/")}
        if manBase:
            pass
        elif variant == "material_base5":
            baseline.add(root / "com/rexhub/createapparel/client/garment/CitizenTextureCache.java")
        elif material:
            for name in ("ApparelRenderFrame", "LoadoutRenderSnapshot", "RuntimeGarmentTextureCache"):
                baseline.add(root / ("com/rexhub/createapparel/client/garment/" + name + ".java"))
        for path in baseline:
            original = reference / path
            original.parent.mkdir(parents=True, exist_ok=True)
            original.write_bytes(subprocess.check_output(["git", "show", revision + ":" + path.as_posix()]))
        subprocess.run(["git", "apply", "--directory=" + reference.as_posix(),
                        "--include=" + reference.as_posix() + "/src/main/java/*"], input=diff, check=True)
        for name in archive.namelist():
            if name.startswith("src/main/java/") and name.endswith(".java"):
                original = reference / name
                original.parent.mkdir(parents=True, exist_ok=True)
                original.write_bytes(archive.read(name))
                baseline.add(Path(name))

originals = None
if variant == "material_initial":
    from initial import sources
    if sys.argv[2] != "performance":
        raise ValueError("The original tree supports aggregate performance comparisons only")
    originals = sources(dest)
    dest = dest / "main"
for source in (originals if originals is not None else root.rglob("*.java")):
    target = dest / source.relative_to(root)
    target.parent.mkdir(parents=True, exist_ok=True)
    code = originals[source] if originals is not None else source.read_text(encoding="utf8")
    if variant in ("material_base4","material_before","vertex_before","vertex_split") and source.stem in ("MirrorRenderManager","MirrorClientEvents"):
        code = subprocess.check_output(["git","show","e17732421910:"+source.as_posix()],encoding="utf8")
    if variant == "material_slice" and source.stem == "MirrorRenderManager":
        code = code.replace(" && cache.samples.check(frame)", "")
    if restore and source in baseline:
        code = (reference / source).read_text(encoding="utf8")
    if variant == "vertex_lod" and source.stem == "DualEnvelopeDeformer":
        code = code.replace("lod == 1 ? .5 : .25", "lod == 1 ? .25 : .125")
        code = code.replace("lod == 1 ? new float[]{0, .25F, .5F, .75F, 1} : new float[]{0, .5F, 1}",
                            "lod == 1 ? new float[]{0, .5F, 1} : new float[]{0, 1}")
    if sys.argv[4] == "rack_before" and source in baseline:
        code = (reference / source).read_text(encoding="utf8")
    if sys.argv[4] == "rack_before" and source.stem in ("HangerDisplay", "WallHangerRenderer", "ClothingRackRenderer", "CreateApparelClient"):
        code = subprocess.check_output(["git", "show", "e17732421910:" + source.as_posix()], encoding="utf8")
    if source.name == "CommonGarmentRenderer.java" and sys.argv[4] == "off":
        code = subprocess.check_output(["git", "show", "e17732421910:" + source.as_posix()], encoding="utf8")
    if sys.argv[4] == "mesh" and source.stem == "FlexibleGeometryCache":
        code = code.replace("boolean hit = entry.matches(mesh, pose, slope, bend, x, y, z);", "boolean hit = false;")
    if variant in ("verify", "vertex_verify") and source.stem == "FlexibleGeometryCache":
        code = code.replace("vertices.getClass() != BufferBuilder.class",
                            "vertices.getClass() != BufferBuilder.class && !(vertices instanceof com.rexhub.createapparel.perf.VertexParity)")
    if variant in ("vertex_verify", "vertex_attributes") and source.stem == "FlexibleGeometryCache":
        with zipfile.ZipFile("docs-private/ai-context/performance/v0.2.0/rack2.zip") as archive:
            original = archive.read(source.as_posix()).decode()
        legacy = original[original.index("        void submit("):].split("\n        }")[0] + "\n        }\n"
        code = code.replace("        void submit(", legacy.replace("void submit(", "void chained(") + "        void submit(")
        marker = "        entry.submit(transform, vertices, light, overlay, tint);"
        assert marker in code
        code = code.replace(marker, """
        entry.chained(quads, transform, com.rexhub.createapparel.perf.VertexParity.start(true), light, overlay, tint);
        entry.submit(transform, com.rexhub.createapparel.perf.VertexParity.start(false), light, overlay, tint);
        com.rexhub.createapparel.perf.VertexParity.compare();
""" + marker)
    if variant in ("verify", "vertex_verify", "vertex_attributes") and source.stem == "CommonGarmentRenderer":
        anchor = "            if (!nested && source != null"
        assert anchor in code
        code = code.replace(anchor, """
            if (!nested && source != null && resolved != null && slot != null && pose != null) {
                var check = new com.rexhub.createapparel.perf.VertexParity(quads.size());
                renderFlexibleQuads(quads, part, slope, poseStack.last(), check, packedLight, packedOverlay,
                        tint, attachment, bend, buffers.quad);
                check.replay(vertices);
                if (FlexibleGeometryCache.render(source, resolved, slot, pose, quads, slope, bend,
                        attachment.restX, attachment.restY, attachment.restZ, buffers.scratch, poseStack.last(),
                        check, packedLight, packedOverlay, tint)) {
                    check.finish(bend != null);
                    return;
                }
            }
""" + anchor)
    if source.stem == "FlexibleGeometryCache" and variant in ("vertex_uv", "vertex_chain"):
        start = code.index("            for (int p = 0; p < normal; p += 3)")
        if variant == "vertex_uv":
            code = code[:start] + """
            for (int i = 0; i < mesh.indices.length; i += 4, normal += 4) {
                if (data[normal + 3] < 1e-6F) continue;
                for (int j = i; j < i + 4; j++) {
                    int p = mesh.indices[j];
                    vertices.vertex(pose.pose(), data[p], BODY_HEIGHT - data[p + 1], data[p + 2])
                            .color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255)
                            .uv(mesh.uv[j * 2], mesh.uv[j * 2 + 1]).overlayCoords(overlay).uv2(light)
                            .normal(pose.normal(), data[normal], data[normal + 1], data[normal + 2]).endVertex();""" + code[code.index("\n                }", code.index("vertices.vertex(",start)):]
        else:
            a = code.index("vertices.vertex(", start)
            code = code[:a] + """vertices.vertex(TRANSFORMED[p], TRANSFORMED[p + 1], TRANSFORMED[p + 2])
                            .color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255)
                            .uv(mesh.uv[j * 2], mesh.uv[j * 2 + 1]).overlayCoords(overlay).uv2(light)
                            .normal(NORMAL.x, NORMAL.y, NORMAL.z).endVertex();""" + code[code.index(";",a)+1:]
    if source.stem == "FlexibleGeometryCache" and variant == "vertex_raw":
        code = code.replace("entry.submit(transform,", "entry.submit(quads, transform,")
        code = code.replace("void submit(PoseStack.Pose", "void submit(List<Quad> quads, PoseStack.Pose")
        code = code.replace("vertices.vertex(TRANSFORMED[p]", """var tex = quads.get(j / 4).uv().get(j % 4);
                    vertices.vertex(TRANSFORMED[p]""")
        code = code.replace("mesh.uv[j * 2], mesh.uv[j * 2 + 1]",
                            "tex.u() / part.model().textureWidth(), tex.v() / part.model().textureHeight()")
    if source.name == "CitizenRenderer.java":
        for anchor in ("int overlay = LivingEntityRenderer", "private static int previewDepth;"):
            if code.count(anchor) != 1:
                raise ValueError((source, anchor))
        code = code.replace("int overlay = LivingEntityRenderer", """
            lod = com.rexhub.createapparel.perf.Probe.draw(lod, reflection);
            int overlay = LivingEntityRenderer""")
        code = code.replace("private static int previewDepth;", """
    private static int previewDepth;
    @Override public boolean shouldRender(Citizen e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
        boolean draw = super.shouldRender(e,f,x,y,z);
        if (draw && com.rexhub.createapparel.perf.Probe.live && !com.rexhub.createapparel.client.mirror.MirrorRenderManager.INSTANCE.isRenderingReflection())
            com.rexhub.createapparel.perf.Probe.visible++;
        return draw;
    }""")
    displays = ["MannequinRenderer", "ClothingRackRenderer", "WallHangerRenderer"]
    if source.stem in displays:
        start = code.index("{",code.index("public void render("))+1
        code = (code[:start]+f"""
        com.rexhub.createapparel.perf.Probe.display({displays.index(source.stem)},
                com.rexhub.createapparel.client.mirror.MirrorRenderManager.INSTANCE.isRenderingReflection());"""+code[start:])
    if source.stem == "ClothingRackRenderer":
        code = code.replace("var level = rack.getLevel();", """var level = rack.getLevel();
        if (com.rexhub.createapparel.perf.Probe.live && level instanceof com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld)
            com.rexhub.createapparel.perf.Probe.movingRacks++;""")
    if source.name in ("CitizenCheckout.java","Delivery.java"):
        point = "Sales.record(level, offer.ticker(), price);" if source.name.startswith("Citizen") else "success = true;"
        metric = "paid" if source.name.startswith("Citizen") else "received"
        if point not in code:
            raise ValueError((source, point))
        code = code.replace(point,point+f' com.rexhub.createapparel.perf.CommerceTrace.add("{metric}",1);')
    if source.stem == "CitizenRenderer" and variant in ("material_prep", "material_atlas", "material_batch"):
        guard = "lod > 0 && previewDepth == 0 ? CitizenMaterials.wrap(buffer) : buffer"
        if guard not in code:
            raise ValueError(guard)
        code = code.replace(guard, "buffer" if variant == "material_prep" else guard.split(" && ")[1])
    if variant == "material_batch" and source.stem == "CitizenMaterials":
        code = code.replace("if (!ELIGIBLE.computeIfAbsent(model, CitizenMaterials::fits)) return;", "if (texture != null) return;")
    if material and sys.argv[2] == "performance" and source.stem == "MirrorRenderManager":
        anchor = "entry.getValue().restore(cache);"
        if code.count(anchor) != 1:
            raise ValueError(anchor)
        code = code.replace(anchor,"com.rexhub.createapparel.perf.Probe.publication(cache); " + anchor)
    if sys.argv[2] == "profile":
        from hooks import instrument
        code = instrument(source.stem, code, sys.argv[3] == "true", sys.argv[4] == "default", variant.startswith("vertex_") or variant == "material_next" or man)
        if variant in ("vertex_split", "vertex_split_after"):
            from stages import stages
            code = stages(source.stem, code, not restore)
        if material and source.stem == "CitizenRenderer":
            trace = "com.rexhub.createapparel.perf.BatchTrace."
            code = code.replace("int overlay = LivingEntityRenderer", trace + "begin(lod,reflection); int overlay = LivingEntityRenderer")
            code = code.replace('Trace.enter("head");', trace + 'section(1); Trace.enter("head");')
            code = code.replace('CommonGarmentRenderer.renderHumanoid(new', trace + 'section(2); CommonGarmentRenderer.renderHumanoid(new')
            code = code.replace("CommonGarmentRenderer.renderCitizen(",trace + "section(2); CommonGarmentRenderer.renderCitizen(")
            code = code.replace('Trace.enter("hands");', trace + 'section(3); Trace.enter("hands");')
            code = code.replace('Trace.finish();',trace + 'finish(); Trace.finish();')
    if variant == "material_distant":
        far = "com.rexhub.createapparel.perf.FarSuit."
        if source.stem == "RuntimeGarmentTextureCache":
            code = code.replace("CACHE.endFrame();", "CACHE.endFrame(); " + far + "finishFrame();")
            code = code.replace("CACHE.clear();", "CACHE.clear(); " + far + "clear();")
        if source.stem == "CitizenRenderer":
            profile = sys.argv[2] == "profile"
            start = code.index('Trace.enter("body");' if profile else "CommonGarmentRenderer.renderHumanoidSupport(cached.body")
            end = code.index(trace + "section(3);" if profile else "var display = entity.shoppingVisual()")
            code = (code[:start] + "if (previewDepth != 0 || lod < 2 || !" + far
                    + "render(snapshot,appearance,cached.hair,model,poseStack,buffer,light,overlay)) {\n"
                    + code[start:end] + "}\n" + code[end:])
    if variant in ("material_base5","material_support","material_shared","material_composite"):
        from support import prepare
        code=prepare(source.stem, code, variant, sys.argv[2] == "profile")
    if variant in ("material_base4","material_slice","material_depth"):
        from occlusion import instrument_mirrors
        code = instrument_mirrors(source.stem,code,variant,sys.argv[2]=="profile")
    if man:
        from mannequin import prepare
        code = prepare(source.stem, code, variant, sys.argv[2] == "profile")
    if variant == "material_identical":
        from near import identical
        code=identical(source.stem,code)
    target.write_text(code, encoding="utf8")
