package com.rexhub.createapparel.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.MultiBufferSource;
import com.rexhub.createapparel.client.garment.HangerGarment;

public final class HangerDisplay {
    public static final net.minecraft.resources.ResourceLocation MODEL = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
            com.rexhub.createapparel.CreateApparel.MOD_ID, "block/common_hanger");
    public static final net.minecraft.resources.ResourceLocation CLIP_MODEL = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
            com.rexhub.createapparel.CreateApparel.MOD_ID, "block/common_clip_hanger");
    public static final float GARMENT_SCALE = 0.85F;

    private HangerDisplay() { }

    public static void orient(PoseStack poseStack, Direction facing) {
        poseStack.translate(0.5, 0, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        poseStack.translate(-0.5, 0, -0.5);
    }

    public static void renderGarment(HangerGarment garment, PoseStack poseStack, MultiBufferSource buffer,
                                     int light, int overlay) {
        poseStack.pushPose();
        poseStack.scale(GARMENT_SCALE, GARMENT_SCALE, GARMENT_SCALE);
        poseStack.translate(0, garment.lift() / GARMENT_SCALE, 0);
        CommonGarmentRenderer.renderPreparedHanger(garment, poseStack, buffer, light, overlay);
        poseStack.popPose();
    }
}
