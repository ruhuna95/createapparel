"""Test-only Mannequin draw attribution and candidates."""
from support import prepare as instrument_materials
from stages import stages


def prepare(name, code, variant, profile):
    if variant == "material_manparts" and profile and name == "CommonGarmentRenderer":
        code = stages(name, code, True)
    if name=="MannequinGeometry" and profile:
        code=code.replace("import java.util.ArrayList;", "import com.rexhub.createapparel.perf.Trace;\nimport java.util.ArrayList;")
        code=code.replace("        frame++;", """        frame++;
        Trace.add("shapes", SHAPES.size());
        int bytes=0;
        for(var shape:SHAPES) if(shape.geometry!=null) bytes+=4*shape.geometry.data.length;
        Trace.add("shapeBytes",bytes);""")
        code=code.replace("        builds++;", '        builds++; Trace.add("shapeBuilds",1); Trace.enter("shapeBuild");')
        code=code.replace("            FlexibleGeometryCache.forget(capture);", "            FlexibleGeometryCache.forget(capture); Trace.exit();")
        code=code.replace("        shape.geometry.submit(", '        Trace.add("shapeReplay",1); Trace.enter("shapeSend"); shape.geometry.submit(')
        code=code.replace("        return true;", "        Trace.exit(); return true;",1)
    if variant=="material_mansend" and name=="MannequinGeometry" and profile:
        start=code.index("                for (; i < run.end; i += STRIDE) {")
        end=code.index("                }",start)+17
        code=code.replace("    private record Geometry(", """    private static final float[] transformed=new float[MAX_VERTICES*STRIDE];
    private record Geometry(""").replace(code[start:end],"""                Trace.enter("shapeMatrix");
                for (int j=i; j<run.end; j+=STRIDE) {
                    pose.pose().transformPosition(data[j], data[j+1], data[j+2], point);
                    pose.normal().transform(data[j+5], data[j+6], data[j+7], normal);
                    transformed[j]=point.x; transformed[j+1]=point.y; transformed[j+2]=point.z;
                    transformed[j+5]=normal.x; transformed[j+6]=normal.y; transformed[j+7]=normal.z;
                }
                Trace.exit(); Trace.enter("shapeVertex");
                for (; i<run.end; i+=STRIDE) {
                    vertices.vertex(transformed[i],transformed[i+1],transformed[i+2],1,1,1,1,data[i+3],data[i+4],
                            overlay,light,transformed[i+5],transformed[i+6],transformed[i+7]);
                }
                Trace.exit();""")
    if variant in ("material_manboth","material_manlocal"):
        if name=="MannequinRenderer":
            code=code.replace("!(materials instanceof CitizenMaterials page) || !cached.layered()", "false")
            code=code.replace("poseStack, page, light,", "poseStack, materials, light,")
            if variant=="material_manlocal":
                code=code.replace("distant(entity) ? CitizenMaterials.wrap(buffer) : buffer", "buffer")
        if name=="MannequinGeometry":
            code=code.replace("CitizenMaterials materials", "net.minecraft.client.renderer.MultiBufferSource materials")
            code=code.replace("materials.prepare(", "if(materials instanceof CitizenMaterials page) page.prepare(")
    if name=="MannequinRenderer" and variant=="material_manfast":
        code=code.replace("if (!(materials instanceof CitizenMaterials page)", "if (true || !(materials instanceof CitizenMaterials page)")
    if name == "MannequinRenderer":
        if variant=="material_manpage":
            code=code.replace("poseStack, buffer, light, OverlayTexture.NO_OVERLAY);",
                "poseStack, com.rexhub.createapparel.client.garment.CitizenMaterials.wrap(buffer), light, OverlayTexture.NO_OVERLAY);")
        if profile:
            trace="com.rexhub.createapparel.perf.BatchTrace."
            point='Trace.enter("MannequinRenderer"); try {'
            assert point in code
            code=code.replace(point,point+trace+"begin(com.rexhub.createapparel.client.mirror.MirrorRenderManager.INSTANCE.isRenderingReflection()?9:8,false);")
            code=code.replace("        super.render(entity,", "        "+trace+"finish(); super.render(entity,")
            code=code.replace("        model.renderToBuffer(", "        "+trace+"section(2); model.renderToBuffer(")
    return instrument_materials(name,code,variant,profile)
