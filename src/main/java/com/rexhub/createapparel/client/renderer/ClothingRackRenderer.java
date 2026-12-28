package com.rexhub.createapparel.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.client.garment.HangerGarment;
import com.rexhub.createapparel.client.screen.RackPriceOverlay;
import com.rexhub.createapparel.block.HangerGeometry;
import com.rexhub.createapparel.block.RackMountType;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

public final class ClothingRackRenderer implements BlockEntityRenderer<ClothingRackBlockEntity> {
    public ClothingRackRenderer(BlockEntityRendererProvider.Context context) { }

    @Override
    public void render(ClothingRackBlockEntity rack, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int light, int overlay) {
        var level = rack.getLevel();
        if (level == null) return;
        var state = rack.getBlockState();
        var upperPos = rack.getBlockPos().above();
        var facing = state.getValue(ClothingRackBlock.FACING);
        var mount = state.getValue(ClothingRackBlock.MOUNT);
        boolean leftConnected = state.getValue(ClothingRackBlock.LEFT_CONNECTED);
        boolean rightConnected = state.getValue(ClothingRackBlock.RIGHT_CONNECTED);
        boolean sale = rack.display().active();
        var sample = sale ? HangerGarment.prepare(rack.display().sample(rack.getLevel().registryAccess())) : null;
        int displayLight = LevelRenderer.getLightColor(level, upperPos);
        poseStack.pushPose();
        HangerDisplay.orient(poseStack, facing);
        for (int slot = 0; slot < 4; slot++) {
            if (!mount.isSlotUsable(leftConnected, rightConnected, slot)) continue;
            var garment = sale ? sample : HangerGarment.prepare(rack.garment(slot));
            if (garment == null) continue;
            poseStack.pushPose();
            var anchor = HangerGeometry.rackAnchor(mount, slot);
            poseStack.translate(anchor.x, anchor.y + 1, anchor.z);
            if (mount == RackMountType.FLOOR) poseStack.mulPose(Axis.YP.rotationDegrees(90));
            HangerDisplay.renderGarment(garment, poseStack, buffer, displayLight, overlay);
            poseStack.popPose();
        }
        poseStack.popPose();
        RackPriceOverlay.renderTag(rack, poseStack, buffer, displayLight, overlay);
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(ClothingRackBlockEntity blockEntity) {
        return blockEntity.getRenderBoundingBox();
    }
}
