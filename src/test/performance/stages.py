"""Separate arithmetic and submission on live inputs using temporary arrays in diagnostic JVMs only."""


def stages(name, code, optimized):
    if name == "FlexibleGeometryCache":
        start = code.index("            int sentVertices = 0;")
        end = code.index("\n        }", start)
        position = "i * 3" if not optimized else "mesh.indices[i]"
        normal = "i * 3" if not optimized else "(i / 4) * 3"
        count = "mesh.positions.length" if optimized else "mesh.indices.length"
        point = "i * 3" if optimized else "mesh.indices[i]"
        stride = 4 if optimized else 1
        uv = "var uv = mesh.uv;" if optimized else """
            Trace.enter("flexUV");
            var model = part.model();
            var uv = tex;
            for (int i=0; i<mesh.indices.length; i++) {
                var t = quads.get(i / 4).uv().get(i % 4);
                uv[i*2] = t.u() / model.textureWidth();
                uv[i*2+1] = t.v() / model.textureHeight();
            }
            Trace.exit();"""
        send = """vertices.vertex(xyz[p], xyz[p+1], xyz[p+2], red, green, blue, 1, uv[i*2], uv[i*2+1],
                        overlay, light, norm[n], norm[n+1], norm[n+2]);""" if optimized else """
                vertices.vertex(xyz[p], xyz[p+1], xyz[p+2]).color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255)
                        .uv(uv[i*2], uv[i*2+1]).overlayCoords(overlay).uv2(light)
                        .normal(norm[n], norm[n+1], norm[n+2]).endVertex();"""
        code = code[:start] + f"""
            int normal = mesh.positions.length * 3;
            Trace.enter("flexPosition");
            for (int i=0; i<{count}; i++) {{
                int p = {point};
                var v = pose.pose().transform(vec.set(data[p], BODY_HEIGHT-data[p+1], data[p+2], 1));
                xyz[i*3]=v.x; xyz[i*3+1]=v.y; xyz[i*3+2]=v.z;
            }}
            Trace.exit(); Trace.enter("flexNormal");
            for (int i=0; i<mesh.indices.length; i+={stride}) {{
                int q = normal + (i & ~3), n = {normal};
                var v = pose.normal().transform(dir.set(data[q],data[q+1],data[q+2]));
                norm[n]=v.x; norm[n+1]=v.y; norm[n+2]=v.z;
            }}
            Trace.exit();
            {uv}
            Trace.enter("flexSend");
            float red=(tint >> 16 & 255)/255F, green=(tint >> 8 & 255)/255F, blue=(tint & 255)/255F;
            for (int i=0; i<mesh.indices.length; i++) {{
                if (data[normal + (i & ~3) + 3] < 1e-6F) continue;
                int p = {position}, n = {normal};
                {send}
            }}
            Trace.exit();""" + code[end:]
        return code.replace("        void submit(", """
        static final float[] xyz=new float[MAX_FLOATS*3], norm=new float[MAX_FLOATS*3], tex=new float[MAX_FLOATS*2];
        static final org.joml.Vector4f vec = new org.joml.Vector4f();
        static final Vector3f dir = new Vector3f();
        void submit(""")
    if name != "CommonGarmentRenderer":
        return code
    code = code.replace("private boolean inUse;", """private boolean inUse;
        private float[] tex = new float[0];""").replace("if (points.length < positions", """if (tex.length < faces*8) tex = new float[faces*8];
            if (points.length < positions""")
    for label, count, w, h in [("env", "mesh.quadCount()*4", "part.textureWidth()", "part.textureHeight()"),
                                ("rigid", "mesh.cornerCount()", "textureWidth", "textureHeight")]:
        original = f"mesh.u(corner) / {w}, mesh.v(corner) / {h}"
        assert original in code
        marker = 'Trace.enter("submitUV");' if label == "env" else 'Trace.enter("rigidSend");'
        assert marker in code
        code = code.replace(original, "buffers.tex[corner*2], buffers.tex[corner*2+1]").replace(marker, f"""
            Trace.enter("{label}UV");
            for (int corner=0; corner<{count}; corner++) {{
                buffers.tex[corner*2] = mesh.u(corner) / {w};
                buffers.tex[corner*2+1] = mesh.v(corner) / {h};
            }}
            Trace.exit();
            {marker}""")
    start = code.index("pose.normal().transform(buffers.scratch.set(mesh.normal(n)")
    end = code.index("for (int i = 0; i < 4; i++)", start)
    block = code[start:code.index("float nx",start)]
    code = code[:start] + """float nx=buffers.normals[n], ny=buffers.normals[n+1], nz=buffers.normals[n+2];
                """ + code[end:]
    return code.replace('Trace.enter("rigidSend");', """
            Trace.enter("rigidNormal");
            for (int n=0; n<mesh.cornerCount()/4*3; n+=3) {
                """ + block + """
                buffers.normals[n]=buffers.scratch.x; buffers.normals[n+1]=buffers.scratch.y; buffers.normals[n+2]=buffers.scratch.z;
            }
            Trace.exit(); Trace.enter("rigidSend");""")
