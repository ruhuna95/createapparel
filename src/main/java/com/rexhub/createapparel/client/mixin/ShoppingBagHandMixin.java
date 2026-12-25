package com.rexhub.createapparel.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.mojang.blaze3d.systems.RenderSystem;
import com.rexhub.createapparel.client.renderer.ShoppingBagPose;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class ShoppingBagHandMixin {
    @Inject(method = "renderItem", at = @At("HEAD"))
    private void createapparel$hang(LivingEntity wearer, ItemStack stack, ItemDisplayContext context, boolean left,
            PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (!(stack.getItem() instanceof ShoppingBags.Bag bag)) return;
        pose.pushPose();
        if (context.firstPerson()) pose.translate(left ? 0.15 : -0.15, 0.26, -0.18);
        ShoppingBagPose.hang(pose, RenderSystem.getInverseViewRotationMatrix(), bag.style.height(), context.firstPerson());
    }

    @Inject(method = "renderItem", at = @At("RETURN"))
    private void createapparel$restore(LivingEntity wearer, ItemStack stack, ItemDisplayContext context, boolean left,
            PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (stack.getItem() instanceof ShoppingBags.Bag) pose.popPose();
    }
}
