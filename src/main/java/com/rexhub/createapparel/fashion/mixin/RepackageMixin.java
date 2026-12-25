package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.repackager.PackageRepackageHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;
import java.util.Map;

@Mixin(value = PackageRepackageHelper.class, remap = false)
abstract class RepackageMixin {
    @Shadow protected Map<Integer, List<ItemStack>> collectedPackages;
    @Inject(method = "repack", at = @At("RETURN"))
    private void createapparel$inherit(int order, RandomSource random, CallbackInfoReturnable<List<BigItemStack>> cir) {
        com.rexhub.createapparel.commerce.CitizenCheckout.inherit(collectedPackages.get(order), cir.getReturnValue(), order);
    }
}
