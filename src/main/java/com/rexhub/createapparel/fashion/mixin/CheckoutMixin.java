package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rexhub.createapparel.commerce.ShopCheck;
import com.simibubi.create.content.logistics.stockTicker.*;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour.RequestType;
import com.simibubi.create.content.logistics.packager.IdentifiedInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

@Mixin(value = StockTickerInteractionHandler.class, remap = false)
abstract class CheckoutMixin {
    @Inject(method = "interactWithShop", at = @At("HEAD"), cancellable = true)
    private static void createapparel$validate(Player player, Level level, BlockPos pos, ItemStack item, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server)) return;
        var list = ShoppingListItem.getList(item);
        if (list != null && !ShopCheck.validate(server, list).allowed(player)) ci.cancel();
    }

    @WrapOperation(method = "interactWithShop", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/logistics/stockTicker/StockTickerBlockEntity;broadcastPackageRequest(Lcom/simibubi/create/content/logistics/packagerLink/LogisticallyLinkedBehaviour$RequestType;Lcom/simibubi/create/content/logistics/stockTicker/PackageOrder;Lcom/simibubi/create/content/logistics/packager/IdentifiedInventory;Ljava/lang/String;)Z"))
    private static boolean createapparel$record(StockTickerBlockEntity ticker, RequestType type, PackageOrder order,
            IdentifiedInventory ignored, String address, Operation<Boolean> original,
            Player player, Level level, BlockPos pos, ItemStack item) {
        boolean accepted = original.call(ticker, type, order, ignored, address);
        if (accepted && !order.isEmpty() && level instanceof ServerLevel server) {
            var list = ShoppingListItem.getList(item);
            if (list != null) com.rexhub.createapparel.commerce.Sales.record(server, pos, list.bakeEntries(level, null).getSecond());
        }
        return accepted;
    }
}
