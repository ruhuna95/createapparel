package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import net.minecraft.world.item.ItemStack;

@Mixin(value = PackagerBlockEntity.class, remap = false)
abstract class BagOutputMixin {
    @ModifyExpressionValue(method = "attemptToSend", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/logistics/box/PackageItem;containing(Lnet/neoforged/neoforge/items/ItemStackHandler;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack createapparel$wrap(ItemStack created) {
        return ShoppingBags.convert((PackagerBlockEntity) (Object) this, created);
    }
}
