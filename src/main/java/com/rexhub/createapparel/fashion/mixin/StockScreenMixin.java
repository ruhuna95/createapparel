package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import com.rexhub.createapparel.commerce.SalesDisplay;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = StockKeeperRequestScreen.class, remap = false)
abstract class StockScreenMixin {
    @Shadow boolean encodeRequester;
    @Inject(method = "<init>", at = @At("RETURN"))
    private void createapparel$configure(CallbackInfo ci) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null && SalesDisplay.equipment(player.getMainHandItem())) encodeRequester = true;
    }
}
