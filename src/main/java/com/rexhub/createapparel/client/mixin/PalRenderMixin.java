package com.rexhub.createapparel.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import com.rexhub.createapparel.client.renderer.CommonGarmentRenderer;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
abstract class PalRenderMixin {
    // PAL filters ordinary render layers in its first-person pass. Use the final visible arms here.
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void createapparel$firstPerson(EntityModel<?> model, PoseStack pose, VertexConsumer vertices,
            int light, int overlay, int color, Operation<Void> draw, LivingEntity entity, float yaw, float partial,
            PoseStack rendererPose, MultiBufferSource buffers, int packedLight) {
        if (!(entity instanceof LocalPlayer player) || !FirstPersonMode.isFirstPersonPass()
                || player != Minecraft.getInstance().getCameraEntity() || !(model instanceof PlayerModel<?> humanoid)
                || player.isSpectator() || player.isInvisible()) {
            draw.call(model, pose, vertices, light, overlay, color);
            return;
        }

        var snapshot = ClientApparelInventories.snapshot(player);
        var right = snapshot.firstPersonArm(HumanoidArm.RIGHT);
        var left = snapshot.firstPersonArm(HumanoidArm.LEFT);
        boolean showRight = humanoid.rightArm.visible;
        boolean showLeft = humanoid.leftArm.visible;
        boolean rightSleeve = humanoid.rightSleeve.visible;
        boolean leftSleeve = humanoid.leftSleeve.visible;
        try {
            if (!right.body().isEmpty()) humanoid.rightArm.visible = humanoid.rightSleeve.visible = false;
            if (!left.body().isEmpty()) humanoid.leftArm.visible = humanoid.leftSleeve.visible = false;
            draw.call(model, pose, vertices, light, overlay, color);
        } finally {
            humanoid.rightArm.visible = showRight;
            humanoid.leftArm.visible = showLeft;
            humanoid.rightSleeve.visible = rightSleeve;
            humanoid.leftSleeve.visible = leftSleeve;
        }
        if (showRight) CommonGarmentRenderer.renderFirstPersonArm(right, snapshot, HumanoidArm.RIGHT,
                humanoid.rightArm, pose, buffers, light, overlay);
        if (showLeft) CommonGarmentRenderer.renderFirstPersonArm(left, snapshot, HumanoidArm.LEFT,
                humanoid.leftArm, pose, buffers, light, overlay);
    }
}
