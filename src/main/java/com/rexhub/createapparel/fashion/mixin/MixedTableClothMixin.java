package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.rexhub.createapparel.commerce.ShopList;
import com.simibubi.create.content.logistics.tableCloth.TableClothBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TableClothBlockEntity.class, remap = false)
abstract class MixedTableClothMixin {
    @Inject(method = "useShop", at = @At("HEAD"), cancellable = true)
    private void createapparel$preserveList(Player player, CallbackInfoReturnable<ItemInteractionResult> cir) {
        if (player instanceof ServerPlayer server && ShopList.addToMixedList(server,
                ((TableClothBlockEntity) (Object) this).getBlockPos())) cir.setReturnValue(ItemInteractionResult.SUCCESS);
    }
}
