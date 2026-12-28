package com.rexhub.createapparel.fashion.mixin;

import com.rexhub.createapparel.commerce.ShopList;
import com.rexhub.createapparel.item.ItemData;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem.ShoppingList;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ShoppingListItem.class, remap = false)
abstract class ShoppingListItemMixin {
    @Inject(method = "getList", at = @At("RETURN"), cancellable = true)
    private static void createapparel$read(ItemStack stack, CallbackInfoReturnable<ShoppingList> cir) {
        if (cir.getReturnValue() == null) return;
        var list = cir.getReturnValue().duplicate();
        var tag = ItemData.readOrEmpty(stack);
        ShopList.tables(list).merge(tag.getCompound("ApparelTables"));
        ShopList.lines(list).addAll(tag.getList("ApparelLines", Tag.TAG_COMPOUND));
        cir.setReturnValue(list);
    }

    @Inject(method = "saveList", at = @At("RETURN"))
    private static void createapparel$write(ItemStack stack, ShoppingList list, String address, CallbackInfoReturnable<ItemStack> cir) {
        ItemData.update(cir.getReturnValue(), tag -> {
            tag.remove("ApparelLines");
            tag.remove("ApparelTables");
            if (ShopList.lines(list).isEmpty()) return;
            tag.put("ApparelLines", ShopList.lines(list).copy());
            tag.put("ApparelTables", ShopList.tables(list).copy());
        });
    }
}
