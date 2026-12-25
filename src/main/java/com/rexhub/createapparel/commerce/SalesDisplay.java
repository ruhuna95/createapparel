package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.simibubi.create.content.logistics.BigItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import com.rexhub.createapparel.apparel.ApparelLoadout;
import com.rexhub.createapparel.item.MannequinItem;
import com.rexhub.createapparel.item.ClothingRackItem;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.garment.HangerGarments;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.ListTag;

public final class SalesDisplay {
    public static final String KEY = "ApparelShop";
    private CompoundTag data = new CompoundTag();
    private int revision;

    public int revision() { return revision; }

    public boolean active() { return data.hasUUID("Display"); }

    public void read(CompoundTag tag) {
        var next = tag.getCompound(KEY);
        if (data.equals(next)) return;
        data = next.copy();
        revision++;
    }

    public void write(CompoundTag tag) { if (active()) tag.put(KEY, data.copy()); }

    public List<Offer> offers(BlockPos pos) {
        return offers(pos, -1);
    }

    public List<Offer> offers(BlockPos pos, int slot) {
        if (!active()) return List.of();
        var dimension = ResourceLocation.tryParse(data.getString("Dimension"));
        if (dimension == null || !data.hasUUID("Owner") || !data.hasUUID("Network")) return List.of();
        List<Offer> result = new ArrayList<>();
        for (var entry : data.getList("Lines", Tag.TAG_COMPOUND)) {
            var line = (CompoundTag) entry;
            if (slot >= 0 && slot != line.getInt("Slot")) continue;
            var source = new PurchasedRegisterRef(data.getUUID("Display"), data.getUUID("Network"), line.getInt("Slot"), dimension, pos);
            var sample = ItemStack.of(line.getCompound("Sample"));
            if (!sample.isEmpty()) result.add(new Offer(source, data.getUUID("Owner"), BlockPos.of(data.getLong("Ticker")),
                    data.getString("Address"), List.of(new BigItemStack(sample, 1)), ItemStack.of(line.getCompound("Price")), line.getInt("Amount")));
        }
        return result;
    }

    public static boolean equipment(ItemStack item) {
        return item.getItem() instanceof MannequinItem || item.getItem() instanceof ClothingRackItem;
    }

    public static ShopCheck register(ServerPlayer player, StockTickerBlockEntity ticker, PackageOrderWithCrafts order, String address) {
        var held = player.getMainHandItem();
        if (!equipment(held) || held.getCount() != 1 || registered(held)
                || held.getTagElement("BlockEntityTag") != null || held.getTagElement("EntityTag") != null) return ShopCheck.INVALID_DISPLAY;
        if (ticker.getLevel() != player.level() || !player.canReach(ticker.getBlockPos(), 0)) return ShopCheck.NO_TICKER;
        if (!ticker.behaviour.mayAdministrate(player) || player.isSpectator()) return ShopCheck.DENIED;
        var loadout = held.getItem() instanceof MannequinItem item ? new ApparelLoadout(item.variant().form().slots()) : null;
        var incompatible = loadout == null ? ShopCheck.INVALID_RACK : ShopCheck.INVALID_MANNEQUIN;
        if (order.isEmpty() || order.stacks().size() > (loadout == null ? 1 : ApparelLoadout.SLOT_COUNT)) return incompatible;
        var lines = new ListTag();
        for (var entry : order.stacks()) {
            if (entry.count != 1 || entry.stack.isEmpty()) return incompatible;
            if (ticker.getRecentSummary().getCountOf(entry.stack) < 1) return ShopCheck.OUT_OF_STOCK;
            int slot = 0;
            if (loadout != null) {
                var chosen = loadout.resolveEmptySlot(entry.stack);
                if (chosen.isEmpty()) return incompatible;
                slot = chosen.get().ordinal();
                loadout.setStackInSlot(slot, entry.stack.copyWithCount(1));
            } else if (!HangerGarments.accepts(entry.stack, ((ClothingRackBlock) ((ClothingRackItem) held.getItem()).getBlock()).hangerType())) return incompatible;
            var line = new CompoundTag();
            line.putInt("Slot", slot);
            line.put("Sample", entry.stack.copyWithCount(1).save(new CompoundTag()));
            lines.add(line);
        }
        var shop = new CompoundTag();
        shop.putString("Dimension", player.level().dimension().location().toString());
        shop.putUUID("Owner", player.getUUID());
        shop.putUUID("Network", ticker.behaviour.freqId);
        shop.putString("Address", address);
        shop.putLong("Ticker", ticker.getBlockPos().asLong());
        shop.put("Lines", lines);
        held.getOrCreateTag().put(KEY, shop);
        player.getInventory().setChanged();
        return ShopCheck.OK;
    }

    public static boolean registered(ItemStack item) { return item.getTagElement(KEY) != null; }

    public void place(ServerLevel level, UUID id, ItemStack stack) {
        var shop = stack.getTagElement(KEY);
        if (shop == null) return;
        data = shop.copy();
        revision++;
        data.putUUID("Display", id);
        var currency = Currency.current();
        for (var entry : data.getList("Lines", Tag.TAG_COMPOUND)) {
            var line = (CompoundTag) entry;
            var sample = ItemStack.of(line.getCompound("Sample"));
            var price = GarmentPrices.recommend(level, sample);
            line.put("Price", new ItemStack(currency.baseItem()).save(new CompoundTag()));
            line.putInt("Amount", price.orElse(0));
        }
    }

    public void drop(ItemStack stack) {
        if (!active()) return;
        var shop = data.copy();
        shop.remove("Display");
        for (var entry : shop.getList("Lines", Tag.TAG_COMPOUND)) {
            var line = (CompoundTag) entry;
            line.remove("Price");
            line.remove("Amount");
        }
        stack.getOrCreateTag().put(KEY, shop);
    }

    public ItemStack sample() {
        return ItemStack.of(data.getList("Lines", Tag.TAG_COMPOUND).getCompound(0).getCompound("Sample"));
    }

    public void price(int slot, ItemStack item, int amount) {
        if (amount < 1 || amount > 1000000
                || item.getItem() instanceof com.simibubi.create.content.logistics.filter.FilterItem
                || item.getItem() instanceof com.simibubi.create.content.logistics.tableCloth.ShoppingListItem) return;
        for (var entry : data.getList("Lines", Tag.TAG_COMPOUND)) {
            var line = (CompoundTag) entry;
            if (line.getInt("Slot") != slot) continue;
            if (item.isEmpty()) line.remove("Price");
            else line.put("Price", item.copyWithCount(1).save(new CompoundTag()));
            line.putInt("Amount", amount);
            revision++;
        }
    }
}
