package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import net.minecraft.world.item.ItemStack;

@Mixin(value = PackageItem.class, remap = false)
abstract class PackageOrderMixin {
    @Inject(method = "setOrder", at = @At("RETURN"))
    private static void createapparel$label(ItemStack box, int order, int link, boolean finalLink, int fragment,
            boolean last, PackageOrderWithCrafts context, CallbackInfo ci) {
        com.rexhub.createapparel.commerce.CitizenCheckout.label(box, order);
    }
}
