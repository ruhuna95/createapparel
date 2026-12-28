package com.rexhub.createapparel.client.renderer;

import com.rexhub.createapparel.client.garment.FlexibleGeometryCache;
import com.rexhub.createapparel.client.garment.GarmentRenderContext;
import com.rexhub.createapparel.client.garment.HangerGarment;
import com.rexhub.createapparel.client.garment.GarmentRenderSource;
import com.rexhub.createapparel.client.garment.ResolvedApparelState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.client.garment.CitizenMaterials;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.rexhub.createapparel.apparel.ArmProfile;
import com.rexhub.createapparel.client.apparel.ApparelRenderSnapshot;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Element;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.GarmentPartModel;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedPart;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedSupportPart;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Rotation;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import com.rexhub.createapparel.client.garment.RuntimeGarmentTextureCache;
import com.rexhub.createapparel.client.garment.FlatGarmentGeometry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;
import com.rexhub.createapparel.client.garment.GarmentHemGeometry;
import com.rexhub.createapparel.client.garment.ApparelRenderFrame;
import com.rexhub.createapparel.client.garment.HumanoidRenderPose;
import com.rexhub.createapparel.client.garment.PartBend;
import javax.annotation.Nullable;
import com.rexhub.createapparel.client.garment.FirstPersonApparelState;
import com.rexhub.createapparel.client.garment.HudArmGeometry;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.BakedFace;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Vector3f;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.List;
import java.util.function.Function;

public final class CommonGarmentRenderer {
    private static final float MODEL_UNIT = 1.0F / 16.0F;
    private static final float BODY_HEIGHT = 24.0F;
    private static final Matrix4f ITEM_X_REFLECTION = new Matrix4f().scaling(-1.0F, 1.0F, 1.0F);
    private static final int WHITE = 0xFFFFFF;
    private static final ThreadLocal<EnvelopeBuffers> ENVELOPE_BUFFERS = ThreadLocal.withInitial(EnvelopeBuffers::new);

    private static final class EnvelopeBuffers {
        private float[] points = new float[0], normals = new float[0];
        private final Vector3f scratch = new Vector3f();
        private final Vector3f[] quad = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        private final org.joml.Vector4f vertex = new org.joml.Vector4f();
        private boolean inUse;

        private void capacity(int positions, int faces) {
            if (points.length < positions * 3) points = new float[positions * 3];
            if (normals.length < faces * 4) normals = new float[faces * 4];
        }
    }

    private CommonGarmentRenderer() {
    }

    public static void renderHumanoid(GarmentRenderContext context,
                                      PoseStack poseStack, MultiBufferSource buffer, int light, int overlay) {
        var source = context.apparel();
        var frame = context.preparedFrame() != null ? context.preparedFrame()
                : new ApparelRenderFrame(source::garment, context.bodyPose(), context.lod());
        for (GarmentSlot slot : ResolvedApparelState.RENDER_ORDER) {
            frame.garment(slot).ifPresent(garment -> renderHumanoidGarment(
                    garment, slot, frame, source, context.bodyPose(), source.armProfile(),
                    poseStack, buffer, light, overlay));
        }
    }

    static final class CitizenParts {
        private record Layer(GarmentSlot slot, ResolvedGarment garment, HumanoidPartPose[] attachments) {}
        private final List<Layer> layers = new java.util.ArrayList<>();
        final boolean covered;

        CitizenParts(HumanoidModel<?> model, GarmentRenderSource source) {
            boolean hood = false;
            for (var slot : ResolvedApparelState.RENDER_ORDER) {
                var garment = source.garment(slot).orElse(null);
                if (garment == null) continue;
                var attachments = new HumanoidPartPose[garment.parts().size()];
                for (int i = 0; i < attachments.length; i++) {
                    var part = garment.parts().get(i);
                    hood |= part.semanticName().equals("hood_up");
                    attachments[i] = humanoidGarmentPose(model, source.armProfile(), part);
                }
                layers.add(new Layer(slot, garment, attachments));
            }
            covered = hood || source.garment(GarmentSlot.HEAD).isPresent();
        }
    }

    static void renderCitizen(CitizenParts parts, ApparelRenderFrame frame, GarmentRenderSource source,
                              HumanoidModel<?> model, PoseStack stack, MultiBufferSource buffer, int light, int overlay) {
        for (var layer : parts.layers) {
            drawGarment(layer.garment, layer.slot, frame, source, model, source.armProfile(), stack,
                    buffer, light, overlay, layer.attachments);
        }
    }

    public static void renderFirstPersonArm(FirstPersonApparelState.ArmParts parts,
                                           ApparelRenderSnapshot snapshot, HumanoidArm side, ModelPart arm,
                                           PoseStack poseStack, MultiBufferSource buffer, int light, int overlay) {
        renderFirstPersonArm(parts, snapshot, side, arm, poseStack, buffer, light, overlay, false);
    }

    public static void renderFirstPersonArm(FirstPersonApparelState.ArmParts parts,
                                           ApparelRenderSnapshot snapshot, HumanoidArm side, ModelPart arm,
                                           PoseStack poseStack, MultiBufferSource buffer, int light, int overlay,
                                           boolean rolledSleeves) {
        poseStack.pushPose();
        arm.translateAndRotate(poseStack);
        poseStack.scale(MODEL_UNIT, MODEL_UNIT, MODEL_UNIT);
        poseStack.translate(side == HumanoidArm.RIGHT ? 5 : -5,
                snapshot.armProfile() == ArmProfile.SLIM ? -2.5F : -2.0F, 0);
        for (var part : parts.body()) {
            renderPart(part.model(), part.textureFile(), PartMapping.humanoidSupport(),
                    poseStack, buffer, light, overlay, snapshot.skinTone().tintRgb());
        }
        for (var part : parts.garments()) {
            if (rolledSleeves && !part.semanticName().contains("_hand_")) {
                var type = part.model().translucent() ? RenderType.entityTranslucent(snapshot.texture(part))
                        : RenderType.entityCutoutNoCull(snapshot.texture(part));
                renderFaces(HudArmGeometry.rolledSleeve(part.model()), part.model().textureWidth(), part.model().textureHeight(),
                        PartMapping.humanoidGarment(), poseStack, buffer.getBuffer(type), light, overlay, WHITE);
            } else {
                renderPart(part.model(), snapshot.texture(part), PartMapping.humanoidGarment(),
                        poseStack, buffer, light, overlay, WHITE);
            }
        }
        poseStack.popPose();
    }

    public static void renderItem(
            ResolvedGarment garment,
            ItemDisplayContext displayContext,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            int packedOverlay
    ) {
        var geometry = FlatGarmentGeometry.cached(garment.parts().stream().map(ResolvedPart::model).toList());
        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F, 0.5F);
        applyItemShape(poseStack, garment.definition().defaultSlot(), displayContext, geometry.scaleZ());
        renderCentered(garment, new Vec3(0, 0, 0), geometry.originalBounds().center(), 1,
                poseStack, buffer, packedLight, packedOverlay, RenderType::entityCutoutNoCull, RenderType::entityTranslucent,
                displayContext, null);
        poseStack.popPose();
    }

    private static void applyItemShape(PoseStack poseStack, GarmentSlot slot,
                                       ItemDisplayContext displayContext, float flatScaleZ) {
        if (slot == GarmentSlot.BACK && displayContext == ItemDisplayContext.GUI) {
            poseStack.mulPose(Axis.YP.rotationDegrees(180));
        }
        if (slot == GarmentSlot.HEAD || slot == GarmentSlot.FACE || slot == GarmentSlot.BACK) {
            switch (displayContext) {
                case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND,
                        THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND ->
                        poseStack.mulPose(Axis.XP.rotationDegrees(-90));
                default -> { }
            }
        } else if (slot != GarmentSlot.FEET) {
            poseStack.scale(1, 1, flatScaleZ);
        }
    }

    public static void renderHanger(ItemStack stack, PoseStack poseStack, MultiBufferSource buffer,
                                    int packedLight, int packedOverlay) {
        var prepared = HangerGarment.prepare(stack);
        if (prepared != null) renderPreparedHanger(prepared, poseStack, buffer, packedLight, packedOverlay);
    }

    static void renderPreparedHanger(HangerGarment prepared, PoseStack poseStack, MultiBufferSource buffer,
                                     int packedLight, int packedOverlay) {
        renderCentered(prepared.garment(), new Vec3(0, 0, 0), prepared.attachment(), prepared.depth(),
                poseStack, buffer, packedLight, packedOverlay, RenderType::entityCutoutNoCull, RenderType::entityTranslucent,
                ItemDisplayContext.NONE, prepared.textures());
    }

    public static void renderPreview(ResolvedGarment garment, PoseStack poseStack,
                                     MultiBufferSource buffer, int packedLight, int packedOverlay) {
        var geometry = FlatGarmentGeometry.cached(garment.parts().stream().map(ResolvedPart::model).toList());
        renderPreview(garment, geometry.originalBounds().center(), poseStack, buffer, packedLight, packedOverlay);
    }

    public static void renderPreview(ResolvedGarment garment, Vec3 center, PoseStack poseStack,
                                     MultiBufferSource buffer, int packedLight, int packedOverlay) {
        renderCentered(garment, new Vec3(0, 0, 0), center, 1,
                poseStack, buffer, packedLight, packedOverlay, PreviewRenderType::garment, PreviewRenderType::translucentGarment);
    }

    private static void renderCentered(ResolvedGarment garment, Vec3 anchor, Vec3 center, float scaleZ,
                                       PoseStack poseStack, MultiBufferSource buffer,
                                       int packedLight, int packedOverlay, Function<ResourceLocation, RenderType> renderType,
                                       Function<ResourceLocation, RenderType> translucentRenderType) {
        renderCentered(garment, anchor, center, scaleZ, poseStack, buffer, packedLight, packedOverlay,
                renderType, translucentRenderType, ItemDisplayContext.NONE, null);
    }

    private static void renderCentered(ResolvedGarment garment, Vec3 anchor, Vec3 center, float scaleZ,
                                       PoseStack poseStack, MultiBufferSource buffer,
                                       int packedLight, int packedOverlay, Function<ResourceLocation, RenderType> renderType,
                                       Function<ResourceLocation, RenderType> translucentRenderType,
                                       ItemDisplayContext displayContext,
                                       @Nullable List<RuntimeGarmentTextureCache.TextureReference> textures) {
        poseStack.pushPose();
        poseStack.translate(anchor.x(), anchor.y(), anchor.z());
        poseStack.scale(MODEL_UNIT, MODEL_UNIT, MODEL_UNIT);
        mirrorItemX(poseStack);
        poseStack.scale(1, 1, scaleZ);
        poseStack.translate(-center.x(), -center.y(), -center.z());
        for (int i = 0; i < garment.parts().size(); i++) {
            var part = garment.parts().get(i);
            poseStack.pushPose();
            applyItemPartShape(poseStack, garment.definition().defaultSlot(), displayContext, part);
            renderPart(
                    part.model(),
                    textures == null ? RuntimeGarmentTextureCache.get(part.model(), part.textures(), garment.data())
                            : textures.get(i).get(),
                    PartMapping.item(),
                    poseStack,
                    buffer,
                    packedLight,
                    packedOverlay,
                    WHITE,
                    part.model().translucent() ? translucentRenderType : renderType
            );
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void applyItemPartShape(PoseStack poseStack, GarmentSlot slot,
                                           ItemDisplayContext displayContext, ResolvedPart part) {
        if (slot != GarmentSlot.BACK || !flattensBackStraps(displayContext)
                || !(part.semanticName().equals("torso") || part.semanticName().startsWith("torso_"))) {
            return;
        }
        var flat = FlatGarmentGeometry.cached(List.of(part.model()));
        float attachmentZ = part.semanticName().equals("torso_front")
                ? flat.originalBounds().min().z() : flat.originalBounds().max().z();
        poseStack.translate(0, 0, attachmentZ);
        poseStack.scale(1, 1, flat.scaleZ());
        poseStack.translate(0, 0, -attachmentZ);
    }

    private static boolean flattensBackStraps(ItemDisplayContext displayContext) {
        return switch (displayContext) {
            case GROUND, FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND,
                    THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> true;
            default -> false;
        };
    }

    public static void renderHumanoidGarment(
            ResolvedGarment garment,
            GarmentSlot slot,
            ApparelRenderFrame frame,
            GarmentRenderSource snapshot,
            HumanoidModel<?> playerModel,
            ArmProfile armProfile,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            int packedOverlay
    ) {
        drawGarment(garment, slot, frame, snapshot, playerModel, armProfile, poseStack, buffer,
                packedLight, packedOverlay, null);
    }

    private static void drawGarment(ResolvedGarment garment, GarmentSlot slot, ApparelRenderFrame frame,
                                    GarmentRenderSource snapshot, HumanoidModel<?> playerModel, ArmProfile armProfile,
                                    PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay,
                                    @Nullable HumanoidPartPose[] attachments) {
        poseStack.pushPose();
        poseStack.scale(MODEL_UNIT, MODEL_UNIT, MODEL_UNIT);
        int index = 0;
        for (ResolvedPart part : garment.parts()) {
            ResourceLocation texture = snapshot.texture(part);
            if (buffer instanceof CitizenMaterials materials) materials.prepare(part.model(), texture);
            poseStack.pushPose();
            var attachment = attachments == null ? humanoidGarmentPose(playerModel, armProfile, part) : attachments[index++];
            attachment.apply(poseStack, frame.pose());
            var bend = frame.pose().bend(attachment.part());
            var envelope = frame.envelope(part.model());
            if (envelope.isPresent()) {
                renderEnvelopePart(part.model(), texture, envelope.get(), poseStack, buffer, packedLight, packedOverlay, bend);
            } else if (frame.skirtSlope().isPresent() && part.model().hemGeometry().applies(
                    part.semanticName(), slot, frame.skirtSlope().get())) {
                renderFlexiblePart(part.model(), texture, frame.skirtSlope().get().forSlot(slot),
                        poseStack, buffer, packedLight, packedOverlay, WHITE, attachment, bend,
                        snapshot, part, slot, frame.pose());
            } else if (bend != null) {
                renderFlexiblePart(part.model(), texture, null, poseStack, buffer, packedLight, packedOverlay,
                        WHITE, attachment, bend, snapshot, part, slot, frame.pose());
            } else {
                renderPart(part.model(), texture, PartMapping.humanoidGarment(),
                        poseStack, buffer, packedLight, packedOverlay, WHITE);
            }
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void renderEnvelopePart(GarmentPartModel part, ResourceLocation texture,
                                          com.rexhub.createapparel.client.garment.DualEnvelopeDeformer.Pose envelope,
                                          PoseStack poseStack, MultiBufferSource buffer,
                                          int packedLight, int packedOverlay, @Nullable PartBend bend) {
        var type = RenderType.entityCutoutNoCull(texture);
        VertexConsumer vertices = buffer.getBuffer(type);
        renderIndexedEnvelope(part, envelope, poseStack.last(), vertices, packedLight, packedOverlay, bend);
    }

    private static void renderIndexedEnvelope(GarmentPartModel part,
            com.rexhub.createapparel.client.garment.DualEnvelopeDeformer.Pose envelope,
            PoseStack.Pose pose, VertexConsumer vertices, int packedLight, int packedOverlay, @Nullable PartBend bend) {
        var buffers = ENVELOPE_BUFFERS.get();
        if (buffers.inUse) buffers = new EnvelopeBuffers();
        buffers.inUse = true;
        try {
            var mesh = bend == null ? envelope.mesh() : envelope.meshAtBend(BODY_HEIGHT - bend.jointY());
            buffers.capacity(mesh.positionCount(), mesh.quadCount());
            envelope.positions(mesh, buffers.points, buffers.scratch);
            if (bend != null) {
                for (int p = 0; p < mesh.positionCount() * 3; p += 3) {
                    var point = buffers.scratch.set(buffers.points[p], BODY_HEIGHT - buffers.points[p + 1], buffers.points[p + 2]);
                    bend.transform(point);
                    buffers.points[p] = point.x;
                    buffers.points[p + 1] = BODY_HEIGHT - point.y;
                    buffers.points[p + 2] = point.z;
                }
            }
            mesh.normals(buffers.points, buffers.normals);
            for (int i = 0; i < mesh.positionCount(); i++) {
                int p = i * 3;
                pose.pose().transform(buffers.vertex.set(buffers.points[p], BODY_HEIGHT - buffers.points[p + 1], buffers.points[p + 2], 1));
                buffers.points[p] = buffers.vertex.x; buffers.points[p + 1] = buffers.vertex.y; buffers.points[p + 2] = buffers.vertex.z;
            }
            for (int i = 0; i < mesh.quadCount(); i++) {
                int n = i * 4;
                if (buffers.normals[n + 3] == 0) continue;
                pose.normal().transform(buffers.scratch.set(buffers.normals[n], buffers.normals[n + 1], buffers.normals[n + 2]));
                buffers.normals[n] = buffers.scratch.x; buffers.normals[n + 1] = buffers.scratch.y; buffers.normals[n + 2] = buffers.scratch.z;
            }
            for (int face = 0; face < mesh.quadCount(); face++) {
                int n = face * 4;
                if (buffers.normals[n + 3] == 0) continue;
                for (int i = 0; i < 4; i++) {
                    int corner = face * 4 + i, p = mesh.positionIndex(corner) * 3;
                    vertices.addVertex(buffers.points[p], buffers.points[p + 1], buffers.points[p + 2]).setColor(1F, 1F, 1F, 1F)
                            .setUv(mesh.u(corner) / part.textureWidth(), mesh.v(corner) / part.textureHeight()).setOverlay(packedOverlay).setLight(packedLight)
                            .setNormal(buffers.normals[n], buffers.normals[n + 1], buffers.normals[n + 2]);
                }
            }
        } finally {
            buffers.inUse = false;
        }
    }

    private static void renderFlexiblePart(GarmentPartModel part, ResourceLocation texture,
                                           @Nullable GarmentHemGeometry.Slope slope, PoseStack poseStack,
                                           MultiBufferSource buffer, int packedLight, int packedOverlay, int tint,
                                           HumanoidPartPose attachment, @Nullable PartBend bend,
                                           @Nullable GarmentRenderSource source, @Nullable ResolvedPart resolved,
                                           @Nullable GarmentSlot slot, @Nullable HumanoidRenderPose pose) {
        var type = slope == null && part.translucent() ? RenderType.entityTranslucent(texture) : RenderType.entityCutoutNoCull(texture);
        VertexConsumer vertices = buffer.getBuffer(type);
        var buffers = ENVELOPE_BUFFERS.get();
        boolean nested = buffers.inUse;
        if (nested) buffers = new EnvelopeBuffers();
        buffers.inUse = true;
        try {
            float joint = bend == null ? Float.NaN : BODY_HEIGHT - attachment.restY - bend.jointY();
            var quads = slope == null ? part.hemGeometry().bendQuads(joint) : part.hemGeometry().quads(slope, joint);
            if (!nested && source != null && resolved != null && slot != null && pose != null
                    && FlexibleGeometryCache.render(source, resolved, slot, pose, quads, slope, bend,
                    attachment.restX, attachment.restY, attachment.restZ, buffers.scratch, poseStack.last(),
                    vertices, packedLight, packedOverlay, tint)) return;
            renderFlexibleQuads(quads, part, slope, poseStack.last(), vertices, packedLight, packedOverlay,
                    tint, attachment, bend, buffers.quad);
        } finally {
            buffers.inUse = false;
        }
    }

    private static void renderFlexibleQuads(List<GarmentHemGeometry.Quad> quads,
                                            GarmentPartModel part, @Nullable GarmentHemGeometry.Slope slope,
                                            PoseStack.Pose pose, VertexConsumer vertices, int packedLight, int packedOverlay,
                                            int tint, HumanoidPartPose attachment, @Nullable PartBend bend, Vector3f[] points) {
        for (var quad : quads) {
            for (int i = 0; i < 4; i++) {
                var p = quad.points().get(i);
                var point = points[i];
                if (slope == null) point.set(p.x(), p.y(), p.z());
                else slope.shift(p, quad.depths().get(i), point);
                if (bend != null) {
                    point.set(point.x - attachment.restX, BODY_HEIGHT - point.y - attachment.restY, point.z - attachment.restZ);
                    bend.transform(point);
                    point.set(point.x + attachment.restX, BODY_HEIGHT - point.y - attachment.restY, point.z + attachment.restZ);
                }
            }
            float ux = points[1].x - points[0].x, uy = points[1].y - points[0].y, uz = points[1].z - points[0].z;
            float vx = points[2].x - points[0].x, vy = points[2].y - points[0].y, vz = points[2].z - points[0].z;
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (length < 1e-6F) continue;
            for (int i = 0; i < 4; i++) {
                var point = points[i];
                var uv = quad.uv().get(i);
                vertices.addVertex(pose.pose(), point.x, BODY_HEIGHT - point.y, point.z)
                        .setColor(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255)
                        .setUv(uv.u() / part.textureWidth(), uv.v() / part.textureHeight())
                        .setOverlay(packedOverlay).setLight(packedLight)
                        .setNormal(pose, nx / length, -ny / length, nz / length);
            }
        }
    }

    public static void renderHumanoidSupport(
            List<ResolvedSupportPart> parts,
            HumanoidModel<?> playerModel,
            ArmProfile armProfile,
            int tintRgb,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            int packedOverlay
    ) {
        renderHumanoidSupport(parts, playerModel, armProfile, tintRgb, poseStack, buffer, packedLight, packedOverlay, null);
    }

    static void renderHumanoidSupport(List<ResolvedSupportPart> parts, HumanoidModel<?> playerModel,
                                      ArmProfile armProfile, int tintRgb, PoseStack poseStack, MultiBufferSource buffer,
                                      int packedLight, int packedOverlay, @javax.annotation.Nullable HumanoidRenderPose pose) {
        poseStack.pushPose();
        poseStack.scale(MODEL_UNIT, MODEL_UNIT, MODEL_UNIT);
        for (ResolvedSupportPart part : parts) {
            if (buffer instanceof CitizenMaterials materials) materials.prepareSupport(part.model(), part.textureFile());
            var supportPose = humanoidSupportPose(playerModel, armProfile, part.model());
            poseStack.pushPose();
            if (pose == null) supportPose.apply(poseStack);
            else supportPose.apply(poseStack, pose);
            var bend = pose == null ? null : pose.bend(supportPose.part());
            if (bend == null) {
                renderPart(part.model(), part.textureFile(), PartMapping.humanoidSupport(),
                        poseStack, buffer, packedLight, packedOverlay, tintRgb);
            } else {
                renderFlexiblePart(part.model(), part.textureFile(), null, poseStack, buffer,
                        packedLight, packedOverlay, tintRgb, supportPose, bend, null, null, null, null);
            }
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void renderPart(
            GarmentPartModel part,
            ResourceLocation texture,
            PartMapping mapping,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            int packedOverlay,
            int tintRgb
    ) {
        renderPart(part, texture, mapping, poseStack, buffer, packedLight, packedOverlay,
                tintRgb, part.translucent() ? RenderType::entityTranslucent : RenderType::entityCutoutNoCull);
    }

    private static void renderPart(
            GarmentPartModel part, ResourceLocation texture, PartMapping mapping,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay, int tintRgb,
            Function<ResourceLocation, RenderType> renderType
    ) {
        var type = renderType.apply(texture);
        VertexConsumer vertices = buffer.getBuffer(type);
        for (Element element : part.elements()) {
            boolean rotated = element.rotation() != null && element.rotation().angle() != 0;
            if (rotated) {
                poseStack.pushPose();
                applyRotation(element.rotation(), mapping, poseStack);
            }
            renderElement(
                    element,
                    part.textureWidth(),
                    part.textureHeight(),
                    mapping,
                    poseStack,
                    vertices,
                    packedLight,
                    packedOverlay,
                    tintRgb
            );
            if (rotated) {
                poseStack.popPose();
            }
        }
    }

    private static HumanoidPartPose humanoidGarmentPose(
            HumanoidModel<?> model,
            ArmProfile armProfile,
            ResolvedPart part
    ) {
        String semanticName = part.semanticName();
        if (semanticName.equals("head") || semanticName.equals("head_back") || semanticName.equals("head_up") || semanticName.equals("hood_up")) {
            return new HumanoidPartPose(model.head, 0.0F, 0.0F, 0.0F);
        }
        if (FirstPersonApparelState.isGarmentArm(semanticName)) {
            float armY = armProfile == ArmProfile.SLIM ? 2.5F : 2.0F;
            float centerX = partCenterX(part.model());
            return centerX < 0.0F
                    ? new HumanoidPartPose(model.rightArm, -5.0F, armY, 0.0F)
                    : new HumanoidPartPose(model.leftArm, 5.0F, armY, 0.0F);
        }
        if (semanticName.contains("leg")) {
            return partCenterX(part.model()) < 0.0F
                    ? new HumanoidPartPose(model.rightLeg, -1.9F, 12.0F, 0.0F)
                    : new HumanoidPartPose(model.leftLeg, 1.9F, 12.0F, 0.0F);
        }
        return new HumanoidPartPose(model.body, 0.0F, 0.0F, 0.0F);
    }

    private static HumanoidPartPose humanoidSupportPose(
            HumanoidModel<?> model,
            ArmProfile armProfile,
            GarmentPartModel part
    ) {
        Element reference = part.elements().get(0);
        float centerX = (reference.from().x() + reference.to().x()) * 0.5F;
        String name = reference.name();
        if (name.contains("arm") || name.contains("sleeve")) {
            float armY = armProfile == ArmProfile.SLIM ? 2.5F : 2.0F;
            return centerX < 0.0F
                    ? new HumanoidPartPose(model.rightArm, -5.0F, armY, 0.0F)
                    : new HumanoidPartPose(model.leftArm, 5.0F, armY, 0.0F);
        }
        if (name.contains("leg")) {
            return centerX < 0.0F
                    ? new HumanoidPartPose(model.rightLeg, -1.9F, 12.0F, 0.0F)
                    : new HumanoidPartPose(model.leftLeg, 1.9F, 12.0F, 0.0F);
        }
        return new HumanoidPartPose(model.body, 0.0F, 0.0F, 0.0F);
    }

    private static float partCenterX(GarmentPartModel part) {
        float minX = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        for (Element element : part.elements()) {
            minX = Math.min(minX, Math.min(element.from().x(), element.to().x()));
            maxX = Math.max(maxX, Math.max(element.from().x(), element.to().x()));
        }
        return (minX + maxX) * 0.5F;
    }

    private static void mirrorItemX(PoseStack poseStack) {
        poseStack.mulPose(ITEM_X_REFLECTION);
        poseStack.last().normal().scale(-1.0F, 1.0F, 1.0F);
    }

    private static void applyRotation(Rotation rotation, PartMapping mapping, PoseStack poseStack) {
        if (rotation == null || rotation.angle() == 0.0F) {
            return;
        }
        Vec3 origin = mapping.point(rotation.origin());
        poseStack.translate(origin.x(), origin.y(), origin.z());
        float angle = mapping.humanoid()
                && rotation.axis() != com.rexhub.createapparel.client.garment.ClientGarmentAssets.Axis.Y
                ? -rotation.angle()
                : rotation.angle();
        poseStack.mulPose(switch (rotation.axis()) {
            case X -> Axis.XP.rotationDegrees(angle);
            case Y -> Axis.YP.rotationDegrees(angle);
            case Z -> Axis.ZP.rotationDegrees(angle);
        });
        poseStack.translate(-origin.x(), -origin.y(), -origin.z());
    }

    private static void renderElement(
            Element element,
            int textureWidth,
            int textureHeight,
            PartMapping mapping,
            PoseStack poseStack,
            VertexConsumer vertices,
            int packedLight,
            int packedOverlay,
            int tintRgb
    ) {
        renderIndexedElement(element.mesh(), textureWidth, textureHeight, mapping, poseStack.last(), vertices, packedLight, packedOverlay, tintRgb);
    }

    private static void renderIndexedElement(com.rexhub.createapparel.client.garment.GarmentElementGeometry.Mesh mesh,
            int textureWidth, int textureHeight, PartMapping mapping, PoseStack.Pose pose, VertexConsumer vertices,
            int light, int overlay, int tint) {
        var buffers = ENVELOPE_BUFFERS.get();
        if (buffers.inUse) buffers = new EnvelopeBuffers();
        buffers.inUse = true;
        try {
            buffers.capacity(mesh.positionCount(), mesh.cornerCount() / 4);
            for (int i = 0; i < mesh.positionCount(); i++) {
                int p = i * 3;
                pose.pose().transform(buffers.vertex.set(mesh.coordinate(p), mapping.humanoid() ? BODY_HEIGHT - mesh.coordinate(p + 1) : mesh.coordinate(p + 1), mesh.coordinate(p + 2), 1));
                buffers.points[p] = buffers.vertex.x; buffers.points[p + 1] = buffers.vertex.y; buffers.points[p + 2] = buffers.vertex.z;
            }
            float red = (tint >> 16 & 255) / 255F, green = (tint >> 8 & 255) / 255F, blue = (tint & 255) / 255F;
            for (int face = 0; face < mesh.cornerCount() / 4; face++) {
                int n = face * 3;
                pose.normal().transform(buffers.scratch.set(mesh.normal(n), mapping.humanoid() ? -mesh.normal(n + 1) : mesh.normal(n + 1), mesh.normal(n + 2)));
                float nx = buffers.scratch.x, ny = buffers.scratch.y, nz = buffers.scratch.z;
                for (int i = 0; i < 4; i++) {
                    int corner = face * 4 + i, p = mesh.positionIndex(corner) * 3;
                    vertices.addVertex(buffers.points[p], buffers.points[p + 1], buffers.points[p + 2]).setColor(red, green, blue, 1)
                            .setUv(mesh.u(corner) / textureWidth, mesh.v(corner) / textureHeight).setOverlay(overlay).setLight(light)
                            .setNormal(nx, ny, nz);
                }
            }
        } finally { buffers.inUse = false; }
    }

    private static void renderFaces(List<BakedFace> faces, int textureWidth, int textureHeight, PartMapping mapping,
                                    PoseStack poseStack, VertexConsumer vertices, int packedLight, int packedOverlay,
                                    int tintRgb) {
        var buffers = ENVELOPE_BUFFERS.get();
        if (buffers.inUse) buffers = new EnvelopeBuffers();
        buffers.inUse = true;
        try {
            var pose = poseStack.last();
            float red = (tintRgb >> 16 & 255) / 255F, green = (tintRgb >> 8 & 255) / 255F, blue = (tintRgb & 255) / 255F;
            for (int faceIndex = 0; faceIndex < faces.size(); faceIndex++) {
                var face = faces.get(faceIndex);
                var normal = face.normal();
                pose.normal().transform(buffers.scratch.set(normal.x(), mapping.humanoid() ? -normal.y() : normal.y(), normal.z()));
                float nx = buffers.scratch.x, ny = buffers.scratch.y, nz = buffers.scratch.z;
                for (int vertexIndex = 0; vertexIndex < face.vertices().size(); vertexIndex++) {
                    var vertex = face.vertices().get(vertexIndex);
                    pose.pose().transform(buffers.vertex.set(vertex.x(), mapping.humanoid() ? BODY_HEIGHT - vertex.y() : vertex.y(), vertex.z(), 1));
                    vertices.addVertex(buffers.vertex.x, buffers.vertex.y, buffers.vertex.z).setColor(red, green, blue, 1)
                            .setUv(vertex.u() / textureWidth, vertex.v() / textureHeight).setOverlay(packedOverlay).setLight(packedLight)
                            .setNormal(nx, ny, nz);
                }
            }
        } finally {
            buffers.inUse = false;
        }
    }

    private record HumanoidPartPose(ModelPart part, float restX, float restY, float restZ) {
        private void apply(PoseStack poseStack) {
            poseStack.scale(16, 16, 16);
            part.translateAndRotate(poseStack);
            poseStack.scale(MODEL_UNIT, MODEL_UNIT, MODEL_UNIT);
            poseStack.translate(-restX, -restY, -restZ);
        }

        private void apply(PoseStack poseStack, HumanoidRenderPose pose) {
            var transform = pose.local(part);
            poseStack.last().pose().mul(transform.pose());
            poseStack.last().normal().mul(transform.normal());
            poseStack.translate(-restX, -restY, -restZ);
        }
    }

    private record PartMapping(boolean humanoid) {
        private static final PartMapping ITEM = new PartMapping(false);
        private static final PartMapping HUMANOID = new PartMapping(true);

        private static PartMapping item() {
            return ITEM;
        }

        private static PartMapping humanoidGarment() {
            return HUMANOID;
        }

        private static PartMapping humanoidSupport() {
            return HUMANOID;
        }

        private Vec3 point(Vec3 point) {
            return humanoid
                    ? new Vec3(point.x(), BODY_HEIGHT - point.y(), point.z())
                    : point;
        }
    }

}
