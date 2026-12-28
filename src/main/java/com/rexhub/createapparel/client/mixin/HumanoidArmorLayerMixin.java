package com.rexhub.createapparel.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin {
    @Inject(method = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void createapparel$hideArmor(PoseStack poseStack, MultiBufferSource buffer, LivingEntity entity,
                                         EquipmentSlot slot, int light, HumanoidModel<?> model,
                                         float swing, float amount, float partial, float age, float yaw, float pitch, CallbackInfo callback) {
        if (entity instanceof Player player && ClientApparelInventories.snapshot(player).armorHidden(slot)) {
            callback.cancel();
        }
    }
}
