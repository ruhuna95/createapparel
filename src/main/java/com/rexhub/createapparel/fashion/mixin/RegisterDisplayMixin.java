package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.simibubi.create.content.logistics.redstoneRequester.RedstoneRequesterBlock;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import com.rexhub.createapparel.commerce.SalesDisplay;

@Mixin(value = RedstoneRequesterBlock.class, remap = false)
abstract class RegisterDisplayMixin {
    @Inject(method = "programRequester", at = @At("HEAD"), cancellable = true)
    private static void createapparel$register(ServerPlayer player, StockTickerBlockEntity ticker,
            PackageOrderWithCrafts order, String address, CallbackInfo ci) {
        if (!SalesDisplay.equipment(player.getMainHandItem())) return;
        ci.cancel();
        SalesDisplay.register(player, ticker, order, address).allowed(player);
    }
}
