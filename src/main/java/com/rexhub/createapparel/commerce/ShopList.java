package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem.ShoppingList;
import net.createmod.catnip.data.Couple;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;

public interface ShopList {
    int MAX_LINES = 128;
    int MAX_QUANTITY = 999;

    ListTag createapparel$lines();

    CompoundTag createapparel$tables();

    static CompoundTag tables(ShoppingList list) { return ((ShopList) (Object) list).createapparel$tables(); }

    static ListTag lines(ShoppingList list) { return ((ShopList) (Object) list).createapparel$lines(); }

    static CompoundTag quote(net.minecraft.core.HolderLookup.Provider registries, Offer offer) {
        var tag = offer.source().save();
        tag.put("Item", offer.goods().get(0).stack.saveOptional(registries));
        tag.put("Payment", offer.payment().saveOptional(registries));
        tag.putInt("Amount", offer.amount());
        tag.putLong("Ticker", offer.ticker().asLong());
        tag.putString("Address", offer.address());
        return tag;
    }

    static CompoundTag tableQuote(net.minecraft.core.HolderLookup.Provider registries, Offer offer) {
        var tag = quote(registries, offer);
        tag.put("Goods", OrderData.save(registries, offer.goods()));
        return tag;
    }

    static boolean addToMixedList(ServerPlayer player, net.minecraft.core.BlockPos pos) {
        for (int slot = 0; slot < 9; slot++) {
            var stack = player.getInventory().getItem(slot);
            if (!AllItems.SHOPPING_LIST.isIn(stack)) continue;
            var list = ShoppingListItem.getList(stack);
            if (list == null || lines(list).isEmpty()) continue;
            var level = player.serverLevel();
            var offers = Offer.at(level, pos);
            if (offers.size() != 1) {
                ShopCheck.NO_TICKER.allowed(player);
                return true;
            }
            if (!ShopCheck.validate(level, list).allowed(player)) return true;
            if (list.getPurchases(pos) >= MAX_QUANTITY) {
                ShopCheck.LIMIT.allowed(player);
                return true;
            }
            var offer = offers.get(0);
            var mutable = new ShoppingList.Mutable(list);
            mutable.addPurchases(pos, 1);
            var updated = mutable.toImmutable();
            lines(updated).addAll(lines(list));
            tables(updated).merge(tables(list));
            list = updated;
            if (!offer.availability(level).allowed(player)) return true;
            tables(list).put(Long.toString(pos.asLong()), tableQuote(level.registryAccess(), offer));
            if (ShopCheck.validate(level, list).allowed(player)) {
                player.getInventory().setItem(slot, ShoppingListItem.saveList(stack.copy(), list, offer.address()));
                player.getInventory().setChanged();
            }
            return true;
        }
        return false;
    }

    static void change(ServerPlayer player, Offer offer, int delta) {
        var level = player.serverLevel();
        int slot = player.getInventory().selected;
        var stack = player.getMainHandItem();
        if (!AllItems.SHOPPING_LIST.isIn(stack)) {
            for (int i = 0; i < 9; i++) {
                if (AllItems.SHOPPING_LIST.isIn(player.getInventory().getItem(i))) {
                    slot = i;
                    stack = player.getInventory().getItem(i);
                    break;
                }
            }
        }
        if (!stack.isEmpty() && !AllItems.SHOPPING_LIST.isIn(stack)) {
            player.displayClientMessage(Component.translatable("create.stock_keeper.shopping_list_empty_hand"), true);
            return;
        }
        var list = stack.isEmpty() ? new ShoppingList(new ArrayList<>(), offer.owner(), offer.source().network())
                : ShoppingListItem.getList(stack);
        if (list == null || !list.shopNetwork().equals(offer.source().network()) || !list.shopOwner().equals(offer.owner())) {
            ShopCheck.WRONG_SHOP.allowed(player);
            return;
        }
        var lines = lines(list);
        if (lines.isEmpty() && delta > 0) {
            for (var purchase : list.purchases()) {
                var offers = Offer.at(level, purchase.getValue());
                if (offers.size() != 1) {
                    ShopCheck.NO_TICKER.allowed(player);
                    return;
                }
                if (!offers.get(0).availability(level).allowed(player)) return;
                tables(list).put(Long.toString(purchase.getValue().asLong()), tableQuote(level.registryAccess(), offers.get(0)));
            }
        }
        if (!updateQuantity(level.registryAccess(), lines, offer, delta).allowed(player)) return;
        if (delta > 0 && !ShopCheck.validate(level, list).allowed(player)) return;
        var result = lines.isEmpty() && list.purchases().isEmpty() ? ItemStack.EMPTY
                : ShoppingListItem.saveList(AllItems.SHOPPING_LIST.asStack(), list, offer.address());
        player.getInventory().setItem(slot, result);
        player.getInventory().setChanged();
    }

    static ShopCheck updateQuantity(net.minecraft.core.HolderLookup.Provider registries, ListTag lines, Offer offer, int delta) {
        int index = 0;
        while (index < lines.size() && !offer.source().equals(PurchasedRegisterRef.load(lines.getCompound(index)))) {
            index++;
        }
        boolean existing = index < lines.size();
        int count = existing ? lines.getCompound(index).getInt("Quantity") : 0;
        if ((delta != 1 && delta != -1) || count < 0 || count > MAX_QUANTITY) return ShopCheck.STALE;
        if (!existing && delta < 0) return ShopCheck.UNCHANGED;
        int next = count + delta;
        if (next < 0) return ShopCheck.STALE;
        if (next > MAX_QUANTITY || (!existing && lines.size() >= MAX_LINES)) return ShopCheck.LIMIT;
        if (next == 0) {
            lines.remove(index);
        } else {
            var line = existing && delta < 0 ? lines.getCompound(index) : quote(registries, offer);
            line.putInt("Quantity", next);
            if (existing) lines.set(index, line);
            else lines.add(line);
        }
        return ShopCheck.OK;
    }

    static void bake(net.minecraft.core.HolderLookup.Provider registries, ListTag lines, Couple<InventorySummary> totals) {
        for (var value : lines) {
            var line = (CompoundTag) value;
            int quantity = line.getInt("Quantity");
            long cost = (long) line.getInt("Amount") * quantity;
            if (quantity < 1 || quantity > MAX_QUANTITY || cost <= 0 || cost > Integer.MAX_VALUE) continue;
            totals.getFirst().add(ItemStack.parseOptional(registries, line.getCompound("Item")), quantity);
            totals.getSecond().add(ItemStack.parseOptional(registries, line.getCompound("Payment")), (int) cost);
        }
    }
}
