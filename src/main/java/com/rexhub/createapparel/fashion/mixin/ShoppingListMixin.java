package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.rexhub.createapparel.commerce.ShopList;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem.ShoppingList;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import net.createmod.catnip.data.Couple;
import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ShoppingList.class, remap = false)
abstract class ShoppingListMixin implements ShopList {
    @Unique private final ListTag createapparel$extra = new ListTag();

    @Unique private final CompoundTag createapparel$tables = new CompoundTag();

    @Override public CompoundTag createapparel$tables() { return createapparel$tables; }
    @Override public ListTag createapparel$lines() { return createapparel$extra; }

    @Inject(method = "bakeEntries", at = @At("RETURN"))
    private void createapparel$bake(LevelAccessor level, BlockPos ignore, CallbackInfoReturnable<Couple<InventorySummary>> cir) {
        ShopList.bake(level.registryAccess(), createapparel$extra, cir.getReturnValue());
    }
}
