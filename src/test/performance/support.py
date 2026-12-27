"""Isolated Citizen material comparisons."""
from occlusion import instrument_mirrors

def prepare(name, code, variant, profile):
    if name == "CitizenMaterials":
        if variant == "material_support":
            code = code.replace("HEAD_LIMIT = 128", "HEAD_LIMIT = 0")
        if variant == "material_composite":
            code = code.replace("    private final MultiBufferSource parent;", COMPOSITE+"\n    private final MultiBufferSource parent;")
            code = code.replace("public void prepare(GarmentPartModel model, ResourceLocation id) {", "public void prepare(GarmentPartModel model, ResourceLocation id) { combined=null;")
            code = code.replace("if (tile != null) type = RenderType.entityCutoutNoCull(ID);", """if(combined!=null && combined.tiles.containsKey(texture)){
            tile=combined.tiles.get(texture);
            type=RenderType.entityCutoutNoCull(combined.id);
        }else if (tile != null) type = RenderType.entityCutoutNoCull(ID);""")
        if profile and variant != "material_base5":
            code = code.replace("        VISIBLE_HEADS.clear();\n        if (QUEUE", """        com.rexhub.createapparel.perf.PageProbe.frame(HEADS.size(),LIVE.size(),QUEUE.size()+SUPPORT.size());
        VISIBLE_HEADS.clear();
        if (QUEUE""")
            code = code.replace("        USED.set(index);","        USED.set(index); com.rexhub.createapparel.perf.PageProbe.upload((w+2)*(h+2)*4);")
            code = code.replace("            if (materials.tile != null) VISIBLE_HEADS", """            com.rexhub.createapparel.perf.PageProbe.head(materials.tile != null);
            if (materials.tile != null) VISIBLE_HEADS""")
    if name == "CitizenRenderer":
        if variant == "material_composite":
            code = code.replace("CommonGarmentRenderer.renderHumanoidSupport(cached.body", """            if (materials instanceof CitizenMaterials page) page.combine(CitizenTextureCache.get(appearance,cached.hair));
            CommonGarmentRenderer.renderHumanoidSupport(cached.body""")
            if "page.combine(" not in code:
                raise ValueError("Missing appearance page")
    code = instrument_mirrors(name, code, variant, profile)
    if profile and name=="MirrorRenderManager":
        sample="com.rexhub.createapparel.perf.MirrorSamples."
        code=code.replace("try { BufferUploader.drawWithShader(buffer.end());", "if(!sampling) "+sample+"begin(activeView.depth,candidate.key.iterator().next().blockEntity.getBlockPos()); try { BufferUploader.drawWithShader(buffer.end());")
        code=code.replace('if (sampling) { Trace.enter("queryEnd");', 'if(!sampling) '+sample+'end(); if (sampling) { Trace.enter("queryEnd");')
    return code

COMPOSITE = """
    private record Combined(ResourceLocation id, Map<ResourceLocation, Tile> tiles) {}
    private static final Map<ResourceLocation, Combined> COMBINED = new HashMap<>();
    private Combined combined;

    public void combine(ResourceLocation head) {
        combined=COMBINED.get(head);
        if (combined!=null || COMBINED.size()>=128 || !LIVE.containsKey(head)) return;
        var id=ResourceLocation.fromNamespaceAndPath("createapparel","dynamic/test_combined_"+COMBINED.size());
        var tiles=new HashMap<ResourceLocation,Tile>();
        var image=new NativeImage(128,128,true);
        int slot=0;
        for(var entry:LIVE.entrySet()){
            boolean face=entry.getKey().equals(head);
            if(!face && !CHECKED.contains(entry.getKey()))continue;
            var t=entry.getValue();
            int w=(int)(t.width*SIZE),h=(int)(t.height*SIZE);
            int x=face||w==64?1:67, y=face?67:w==64?1:1+18*slot++;
            for(int i=-1;i<=w;i++)for(int j=-1;j<=h;j++)
                image.setPixelRGBA(x+i,y+j,page.getPixels().getPixelRGBA((int)(t.u*SIZE)+i,(int)(t.v*SIZE)+j));
            tiles.put(entry.getKey(),new Tile(0,x/128f,y/128f,w/128f,h/128f));
        }
        Minecraft.getInstance().getTextureManager().register(id,new DynamicTexture(image));
        combined=new Combined(id,tiles);
        COMBINED.put(head,combined);
    }
"""
