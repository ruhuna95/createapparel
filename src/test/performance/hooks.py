"""Instrumentation points. Fail when measured code changes."""
import re

def instrument(name, code, counters=False, sample_flex=True, vertex=False):
    def replace(a, b):
        nonlocal code
        if a not in code:
            raise ValueError((name, a))
        code = code.replace(a, b)

    def before(anchor, hook):
        replace(anchor, hook + "\n" + anchor)

    def after(anchor, hook):
        replace(anchor, anchor + "\n" + hook)

    def wrap(method, label, begin="", end=""):
        nonlocal code
        match = re.search(r"(?m)^    (?:public|private|protected|static) [^\n{]*?\b"+method+r"\([^;{]*?\)\s*\{",code)
        if not match:
            raise ValueError((name, method))
        a=match.end()
        b=code.index("\n    }",a)
        code=code[:a]+f'\n        Trace.enter("{label}"); try {{ {begin}\n'+code[a:b]+f'\n        }} finally {{ {end} Trace.exit(); }}'+code[b:]

    original=code
    if name == "CitizenRenderer":
        wrap("render","citizen",end="Trace.finish();")
        before("var cached = snapshots.get(entity);",'Trace.enter("snapshot");')
        after("snapshots.put(entity, cached);",'Trace.add("rebuilt",1);')
        after("var snapshot = cached.snapshot();","Trace.exit();")
        before("model.apply(entity, partialTick);",'Trace.enter("model");')
        after("model.apply(entity, partialTick);",'Trace.exit(); Trace.enter("frame");')
        prepared = "cached.equipment" in code
        after("ApparelRenderFrame(cached.equipment, model, lod);" if prepared else "ApparelRenderFrame(snapshot::garment, model, lod);",
              'Trace.exit(); Trace.pose(model,entity.getId(),partialTick,lod,reflection,generation,snapshot,frame);')
        before("CommonGarmentRenderer.renderHumanoidSupport(cached.body" if prepared else "ClientGarmentAssets.INSTANCE.resolveBody",'Trace.enter("body");')
        before("var style = cached.hair" if prepared else "var style = ClientCitizenAssets",'Trace.exit(); Trace.enter("head");')
        before("CommonGarmentRenderer.renderCitizen(" if prepared else "CommonGarmentRenderer.renderHumanoid(new",'Trace.exit();')
        before("var display = entity.shoppingVisual()", 'Trace.enter("hands");')
        before("poseStack.popPose();\n        }\n        super.render", "Trace.exit();")
    elif name in ("MannequinRenderer","WallHangerRenderer","ClothingRackRenderer"):
        wrap("render",name)
    elif name == "HangerDisplay":
        if "void renderHanger(" in code:
            wrap("renderHanger", "rackBare")
        wrap("renderGarment", "displayGarment")
    elif name == "HangerGarment":
        wrap("prepare", "prepareHanger")
        after("if (found != null) return found;", 'Trace.add("hangerMiss",1);')
    elif name == "SalesDisplay":
        wrap("sample", "saleSample")
    elif name == "RackPriceOverlay":
        wrap("renderTag", "priceCheck")
        before("TAG.drawOnRack(", 'Trace.enter("priceDraw");')
        after("TAG.drawOnRack(pose, buffer, light, overlay, offer, editing);", 'Trace.exit();')
    elif name=="CommonGarmentRenderer":
        for method,label in [("renderHumanoid","garments"),("renderHumanoidGarment","slot"),
                             ("renderFlexiblePart","flexible"),("renderIndexedElement","rigid"),
                             ("renderIndexedEnvelope","envelope"),("renderHanger","hangerItem")]:
            wrap(method,label)
        if "void renderCitizen(" in code:
            wrap("renderCitizen","citizenClothing")
            wrap("drawGarment","garmentLayer")
        if "void renderPreparedHanger(" in code:
            wrap("renderPreparedHanger","hangerItem")
        before("ResourceLocation texture = snapshot.texture(part);",'Trace.enter("texture");')
        after("ResourceLocation texture = snapshot.texture(part);",'Trace.exit();')
        before("envelope.positions(mesh, buffers.points, buffers.scratch);",'Trace.add("positionsCount",mesh.positionCount()); Trace.enter("positions");')
        after("envelope.positions(mesh, buffers.points, buffers.scratch);",'Trace.deformed(Trace.exit(),mesh.positionCount(),mesh.quadCount());')
        before("mesh.normals(buffers.points, buffers.normals);",'Trace.enter("normals");')
        after("mesh.normals(buffers.points, buffers.normals);",'Trace.exit(); Trace.enter("matrix");')
        before("for (int face = 0; face < mesh.quadCount(); face++)", 'Trace.exit(); Trace.enter("submitUV");')
        if not vertex:
            before("int n = face * 4;",'Trace.add("envelopeQuads",1);')
        before("bend.transform(point);",'Trace.add("bend",1);')
        if not vertex:
            before("int corner = face * 4 + i, p = mesh.positionIndex(corner) * 3;",'if(i==0) Trace.add("indexedVertices",4);')
        after("packedOverlay, packedLight, buffers.normals[n], buffers.normals[n + 1], buffers.normals[n + 2]);\n                }\n            }","Trace.exit();")
        before("VertexConsumer vertices = buffer.getBuffer(type);",'Trace.buffer(type);')
        if vertex:
            for prefix in ["RenderType.entityCutoutNoCull(texture)", "slope == null", "renderType.apply(texture)"]:
                before("var type = " + prefix, 'Trace.enter("type");')
            before("Trace.buffer(type);", 'Trace.exit();')
            before("VertexConsumer vertices = buffer.getBuffer(type);", 'Trace.beginBuffer();')
            after("VertexConsumer vertices = buffer.getBuffer(type);", 'Trace.exit(); Trace.consumer(vertices);')
            before("var type = part.model().translucent() ? RenderType.entityTranslucent", 'Trace.enter("type");')
            after(": RenderType.entityCutoutNoCull(snapshot.texture(part));", 'Trace.exit(); Trace.buffer(type); Trace.beginBuffer(); var dst = buffer.getBuffer(type); Trace.exit(); Trace.consumer(dst);')
            replace("poseStack, buffer.getBuffer(type), light", "poseStack, dst, light")
            before("buffers.capacity(mesh.positionCount(), mesh.cornerCount() / 4);", 'Trace.view("rigidVertices", mesh.cornerCount()); Trace.enter("rigidPosition");')
            before("float red = (tint >> 16", 'Trace.exit(); Trace.enter("rigidSend");')
            after("overlay, light, nx, ny, nz);\n                }\n            }", 'Trace.exit();')
            before("for (int i = 0; i < mesh.quadCount(); i++)", 'Trace.exit(); Trace.enter("envNormal");')
            after("if (buffers.normals[n + 3] == 0) continue;\n                for (int i = 0; i < 4; i++) {", 'if(i==0) envSent += 4;')
            before('Trace.enter("submitUV");', 'int envSent = 0;')
            after("packedOverlay, packedLight, buffers.normals[n], buffers.normals[n + 1], buffers.normals[n + 2]);\n                }\n            }\nTrace.exit();", 'Trace.view("envVertices", envSent);')
            before("var point = points[i];\n                var uv", 'if (i==0) Trace.view("fallbackVertices",4);')
        if sample_flex:
            replace("for (var quad : quads) {\n            for (int i = 0; i < 4; i++) {\n                var p = quad.points().get(i);",
                    """for (var quad : quads) {
                boolean sample = Trace.sampleFlex();
                long t0 = sample ? System.nanoTime() : 0;
                for (int i = 0; i < 4; i++) {
                    var p = quad.points().get(i);""")
            before("float ux = points[1].x - points[0].x", "long t1=sample?System.nanoTime():0;")
            replace("if (length < 1e-6F) continue;\n            for (int i = 0; i < 4; i++) {\n                var point = points[i];",
                    """if (length < 1e-6F) continue;
                Trace.add("flexVertices",4);
                long t2=sample?System.nanoTime():0;
                for (int i = 0; i < 4; i++) {
                    var point = points[i];""")
            after(".normal(pose.normal(), nx / length, -ny / length, nz / length).endVertex();\n            }",
                  "if(sample) Trace.flex(t0,t1,t2,System.nanoTime());")
    elif name == "FlexibleGeometryCache":
        before("if (!hit) entry.update", """
        Trace.flexPart(hit, mesh.indices.length, mesh.positions.length);
        if (!hit) Trace.enter("flexCompute");""")
        submit = "entry.submit(" + ("quads, " if "entry.submit(quads" in code else "") + "transform, vertices, light, overlay, tint);"
        before(submit, """
        if (!hit) Trace.exit();
        Trace.enter("flexSubmit");""")
        after(submit, "Trace.exit();")
        if vertex:
            if "void submitAttributes(" in code:
                a = code.index("private void submitAttributes(")
                b = code.index("\n        }", a)
                body = code[a:b].replace("int normal =", "int emitted = 0; int normal =")
                body = body.replace("continue;", "continue; emitted += 4;")
                code = code[:a] + body + '\n            Trace.view("flexVertices", emitted);' + code[b:]
            start = code.index("        void submit(")
            end = code.index("\n        }", start)
            body = code[start:end]
            body = body.replace("int normal = mesh.positions.length * 3;", "int sentVertices = 0;\n            int normal = mesh.positions.length * 3;")
            body = body.replace("if (data[normal + 3] < 1e-6F) continue;", "if (data[normal + 3] < 1e-6F) continue;\nsentVertices += 4;")
            assert "sentVertices += 4;" in body
            code = code[:start] + body + code[end:]
            marker = start + len(body)
            code = code[:marker] + '\n            Trace.view("flexVertices", sentVertices);' + code[marker:]
    elif name=="ClientGarmentAssets":
        wrap("resolve","resolveItem")
    elif name=="GarmentHemGeometry":
        wrap("bottomGeometry","fallback")
    elif name=="LegEnvelopeGeometry":
        after("LegEnvelopeGeometry(HumanoidModel<?> player, HumanoidRenderPose pose) {",'Trace.enter("legs");')
        replace("\n    }\n\n    public LegEnvelopeGeometry(HumanoidModel<?> player, ClientGarmentAssets",
                '\n        Trace.exit();\n    }\n\n    public LegEnvelopeGeometry(HumanoidModel<?> player, ClientGarmentAssets')
        before("fitGarment(garment);",'Trace.add("fitGarment",1);')
    elif name=="ApparelRenderFrame":
        if "equipment.lastLod" in code:
            after("equipment.legs.matches(pose.legs())) {",'Trace.view("layersReused",1);')
        before("Optional<GarmentHemGeometry.Slope> bottomSlope =", 'Trace.enter("layers");')
        after(".underCoat(coat)).or(() -> innerSlope);","Trace.exit();")
    elif name=="ResolvedApparelState":
        before("if (cached != null) return cached;",'Trace.add(cached==null?"garmentMiss":"garmentHit",1);')
    elif name=="RenderResourceCache":
        after("Entry<V> entry = entries.get(key);",'Trace.add(entry==null?"miss":"hit",1);')
        before("if (entry == null || !entry.valid)",'Trace.add(entry==null||!entry.valid?"refMiss":"refHit",1);')
    elif name in ("CitizenTextureCache","RuntimeGarmentTextureCache"):
        wrap("compose",name)
        if name=="RuntimeGarmentTextureCache":
            wrap("get","getItemTexture")
    elif name=="LoadoutRenderSnapshot":
        before("contents = loadout.copyContents();",'Trace.add("snapshots",1);')
    elif name=="MirrorRenderManager":
        wrap("finishFrame","mirror")
        wrap("capture","capture")
        after("var candidates = candidates(frustum, projection, view.last().pose());",
              'Trace.candidates(activeView.depth,activeView.submissions.size(),activeView.clusters.size(),candidates.size(),pool.freePixels()+pool.leasedPixels());')
        before("result.add(new Candidate(frozenKeys",'''if(activeView.depth==0 && Trace.sampleArea()) {
                var boxes = new java.util.ArrayList<double[]>();
                for(var quad:quads) boxes.add(screenBounds(java.util.List.of(quad),projectionView,activeView.mainEye));
                Trace.boxes(boxes,screen);
            }
            if(activeView.depth==0 && cached!=null && cached.ready) Trace.add("ageNs",System.nanoTime()-cached.updatedNanos);''')
        before("pendingBatch = new PendingBatch", 'Trace.batchStart();')
        before("entry.getValue().restore(cache);","Trace.publish(cache);")
        before("publishPendingBatch();","Trace.batchDone();")
        replace("!budget.canStart(System.nanoTime() - started, estimated)) return false;",
                '!budget.canStart(System.nanoTime() - started, estimated)) { Trace.add("deferred",1); return false; }')
        before("renderer.renderLevel(pose,", "Trace.gpuStart(activeView.depth,width,height,scissor); try {")
        after("gameRenderer, light, clipped);","} finally { Trace.gpuEnd(); }")
        after("success = update(candidate, renderer, view, partialTick, finishTime, camera, gameRenderer, light, projection, focused);",
              'if(success) Trace.add(staged?"complete":"childComplete",1);')
    elif name=="MirrorFramebufferPool":
        before("target = targets.removeFirst();",'Trace.add("reuse",1);')
        replace("else target = factory.apply(width, height);",'else { Trace.add("create",1); target = factory.apply(width, height); }')
        after("public void release(RenderTarget target) {",'Trace.add("release",1);')
        replace("} else destroyer.accept(target);",'} else { Trace.add("destroy",1); destroyer.accept(target); }')
        after("freeTargets--;\n        destroyer.accept(target);",'Trace.add("destroy",1);')
    elif name=="CitizenNavigation":
        before("if (!hasLoadedRegion(level, center, extent)) return null;",'CommerceTrace.add("pathAttempt",1);')
        replace("return super.createPath(targets, regionOffset, offsetUpward, accuracy, followRange);",
                """var path = super.createPath(targets, regionOffset, offsetUpward, accuracy, followRange);
            if(path!=null&&path.canReach()) CommerceTrace.add("pathReachable",1);
            return path;""")
    elif name=="CitizenShopping":
        before("if (idle()) return;\n        if (citizen.isPassenger()", 'if(!idle()) CommerceTrace.add(step.name(),1);')
        after("private void savings() {",'CommerceTrace.add("savingsCheck",1);')
        before("if (!canStart() || origin", "long selectionStarted = CommerceTrace.begin(); try {")
        replace("return visit();\n    }\n\n    private boolean visit()",
                "return visit(); } finally { CommerceTrace.end(selectionStarted); }\n    }\n\n    private boolean visit()")
        before("var pos = offer.ticker();",'CommerceTrace.lookup("keeper",offer.ticker());')
        before("for (var entity : level().getEntitiesOfClass", 'long findKeeper=CommerceTrace.clock("keeperQuery",pos); try {')
        replace("return null;\n    }\n\n    private boolean eligible",
                'return null; } finally { CommerceTrace.elapsed("keeperQuery",findKeeper); }\n    }\n\n    private boolean eligible')
        before("var demand = FashionEvaluator.demand(citizen);",'CommerceTrace.add("candidates",candidates.size());')
    elif name=="Offer":
        before("List<Offer> offers = new ArrayList<>();",'CommerceTrace.add("nearby",1);')
        before("return level.hasChunk(", 'CommerceTrace.add("offerChunkChecks",1);')
        before("if (loaded(level, ticker) &&",'long findStation=CommerceTrace.clock("station",ticker); try {')
        replace("return Optional.empty();\n    }\n\n    static boolean neighborsLoaded",
                'return Optional.empty(); } finally { CommerceTrace.elapsed("station",findStation); }\n    }\n\n    static boolean neighborsLoaded')
        before("return availability(level) == ShopCheck.OK;",'CommerceTrace.lookup("stocked",ticker);')
        replace("if (!be.isKeeperPresent())",'''long findKeeper=CommerceTrace.clock("present",ticker);
        boolean present=be.isKeeperPresent();
        CommerceTrace.elapsed("present",findKeeper);
        if (!present)''')
        replace("var stock = be.getRecentSummary();",'''long findStock=CommerceTrace.clock("summary",ticker);
        var stock = be.getRecentSummary();
        CommerceTrace.elapsed("summary",findStock);''')
    elif name=="DeliverySearch":
        before("var positions = FashionWorldIndex",'CommerceTrace.search(center,level.getGameTime()); long searchStarted=System.nanoTime();')
        before("for (var box : level.getEntitiesOfClass",'CommerceTrace.add("packageQuery",1); CommerceTrace.add("indexed",positions.size());')
        replace("settled = 0;\n    }\n\n    private static boolean inside",
                'settled = 0; CommerceTrace.add("searchNs",System.nanoTime()-searchStarted);\n    }\n\n    private static boolean inside')
        before("if (!delivery.mine(box))",'CommerceTrace.add(holder instanceof PackageEntity?"matchPackage":"matchBlock",1);')
        before("moving = shopping.moveTo(target);",'CommerceTrace.add("deliveryPaths",1);')
        replace("if (settled == REST_TICKS) approaches = approaches(citizen, shopping, current);",
                'if (settled == REST_TICKS) { CommerceTrace.add("approach",1); approaches = approaches(citizen, shopping, current); }')
    if counters:
        methods = {
            "Delivery": ["tick", "eat"],
            "CitizenShopping": ["tick", "savings"],
            "Offer": ["nearby"],
            "CitizenCheckout": ["order"],
            "DeliverySearch": ["tick"],
            "DistrictEconomy": ["update"],
            "FashionWorldIndex": ["nearby"],
        }
        for method in methods.get(name, []):
            signature = re.search(r"(?m)^    [\w<>., ]+\b"+method+r"\([^;{]*?\) \{", code)
            if signature is None:
                raise ValueError((name, method))
            a = signature.end()
            b = code.index("\n    }", a)
            label = name+"."+method
            code = (code[:a] + '\n        long measuredStart = System.nanoTime(); try {\n' + code[a:b]
                    + '\n        } finally { CommerceTrace.add("'+label+'Ns", System.nanoTime()-measuredStart);'
                    + ' CommerceTrace.add("'+label+'Calls",1); }' + code[b:])
    if code!=original:
        code=code.replace("\n\nimport ","\n\nimport com.rexhub.createapparel.perf.Trace;\nimport com.rexhub.createapparel.perf.CommerceTrace;\nimport ",1)
    return code
