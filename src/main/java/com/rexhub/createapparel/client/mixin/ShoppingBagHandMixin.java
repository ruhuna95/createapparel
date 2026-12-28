package com.rexhub.createapparel.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.client.renderer.ShoppingBagPose;
import com.rexhub.createapparel.commerce.ShoppingBags;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemInHandRenderer.class)
abstract class ShoppingBagHandMixin {
    @WrapOperation(method = "renderItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V"))
    private void createapparel$hang(ItemRenderer renderer, LivingEntity wearer, ItemStack stack,
            ItemDisplayContext context, boolean left, PoseStack pose, MultiBufferSource buffers, Level level,
            int light, int overlay, int seed, Operation<Void> draw) {
        if (!(stack.getItem() instanceof ShoppingBags.Bag bag)) {
            draw.call(renderer, wearer, stack, context, left, pose, buffers, level, light, overlay, seed);
            return;
        }
        pose.pushPose();
        try {
            if (context.firstPerson()) pose.translate(left ? 0.15 : -0.15, 0.26, -0.18);
            ShoppingBagPose.hang(pose, bag.style.height(), context.firstPerson());
            draw.call(renderer, wearer, stack, context, left, pose, buffers, level, light, overlay, seed);
        } finally {
            pose.popPose();
        }
    }
}
