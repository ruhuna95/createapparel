package com.rexhub.createapparel.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import com.simibubi.create.content.equipment.armor.BacktankArmorLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BacktankArmorLayer.class, remap = false)
public abstract class BacktankArmorLayerMixin {
    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void createapparel$hideBacktankArmorLayer(PoseStack poseStack, MultiBufferSource buffer, int light,
            LivingEntity entity, float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo callback) {
        if (entity instanceof Player player && ClientApparelInventories.snapshot(player).armorHidden(EquipmentSlot.CHEST)) {
            callback.cancel();
        }
    }
}
