"""Isolated LOD0 garment comparison. Keep the original vertex consumer and UVs."""
def identical(name,code):
    helper="com.rexhub.createapparel.perf.IdenticalCloth."
    def swap(before,after):
        nonlocal code
        if code.count(before)!=1:
            raise ValueError((name,before))
        code=code.replace(before,after)
    if name=="RuntimeGarmentTextureCache":
        swap("CitizenMaterials.release(texture);", "CitizenMaterials.release(texture); "+helper+"release(texture);")
        swap("CitizenMaterials.clear();","CitizenMaterials.clear(); "+helper+"clear();")
        swap("return dynamicId;",helper+"register(dynamicId,dynamicTexture); return dynamicId;")
    if name=="CitizenRenderer":
        point="CommonGarmentRenderer.renderCitizen(cached.parts, frame, snapshot, model, poseStack, materials, light, overlay);"
        swap(point,point.replace("materials, light", "lod==0 && previewDepth==0 ? "+helper+"wrap(materials) : materials, light"))
    if name=="CommonGarmentRenderer":
        point="if (buffer instanceof CitizenMaterials materials) materials.prepare(part.model(), texture);"
        swap(point,point+"\n            if (buffer instanceof "+helper[:-1]+" group) group.select(texture,part.model().translucent());")
    return code
