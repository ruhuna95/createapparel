"""Main-view mirror diagnostics injected only into isolated benchmark sources."""

def instrument_mirrors(name, code, variant, profile):
    trace = "com.rexhub.createapparel.perf.MirrorProbe."
    if name == "MirrorOcclusion" and profile:
        code = code.replace("requested = frame;",'requested = frame; '+trace+'add("proof");')
        code = code.replace("GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return false;",
                            'GL15.GL_QUERY_RESULT_AVAILABLE) == 0) { '+trace+'add("late"); return false; }')
        code = code.replace("submitted = frame;",'submitted = frame; '+trace+'add("queries");')
    if name != "MirrorRenderManager":
        return code
    def before(anchor, text):
        nonlocal code
        if code.count(anchor)!=1:
            raise ValueError(anchor)
        code=code.replace(anchor,text+"\n"+anchor)
    before("success = update(candidate, renderer", trace+"capture(activeView.depth,candidate.key.iterator().next().blockEntity.getBlockPos());")
    if not profile:
        return code
    if variant != "material_base4":
        before("if (occlusion.begin(frame,", 'Trace.enter("occlusion");')
        code=code.replace("suspended = suspendHiddenGroups(candidates);\n            }",'suspended = suspendHiddenGroups(candidates);\n            } Trace.exit();')
        before("boolean sampling = activeView", 'Trace.enter("queryStart");')
        before("try { BufferUploader.drawWithShader(buffer.end());", "Trace.exit();")
        code=code.replace("if (sampling) cache.samples.end();",'if (sampling) { Trace.enter("queryEnd"); cache.samples.end(); Trace.exit(); }')
    def decision(items, excluded):
        return ("for(var item : "+items+") { var old=mainView.textures.get(item.key); " + trace +
                "decision(frame,item.key,item.key.iterator().next().blockEntity.getBlockPos(),"+excluded+
                ",item==focused,item.moving,old!=null && old.ready); }")
    before("var oldestBackground =", "if(activeView==mainView){"+decision("candidates","false")+
           (decision("suspended","true") if variant!="material_base4" else "")+"}")
    before('Objects.requireNonNull(shader.getUniform("ReflectionMatrix"))',
           'if(activeView==mainView)'+trace+'draw(candidate.key,candidate.key.iterator().next().blockEntity.getBlockPos(),cache.updated,cache.updatedNanos);')
    return code
