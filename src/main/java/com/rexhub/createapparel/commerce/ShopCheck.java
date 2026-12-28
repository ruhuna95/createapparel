package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem.ShoppingList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;

import static com.rexhub.createapparel.commerce.ShopList.*;

public enum ShopCheck {
    OK(""),
    UNCHANGED(""),
    STALE("message.createapparel.shop.stale"),
    LIMIT("message.createapparel.shop.limit"),
    NO_TICKER("message.createapparel.shop.ticker"),
    NO_KEEPER("create.stock_keeper.keeper_missing"),
    NO_PRICE("create.stock_keeper.no_price_set"),
    OUT_OF_STOCK("create.stock_keeper.out_of_stock"),
    WRONG_SHOP("create.stock_keeper.wrong_network"),
    DENIED("message.createapparel.shop.denied"),
    INVALID_DISPLAY("message.createapparel.shop.invalid"),
    INVALID_RACK("message.createapparel.shop.rack"),
    INVALID_MANNEQUIN("message.createapparel.shop.mannequin");

    private final String message;

    ShopCheck(String message) {
        this.message = message;
    }

    public boolean allowed(Player player) {
        if (this == OK) return true;
        if (!message.isEmpty()) player.displayClientMessage(Component.translatable(message), true);
        return false;
    }

    private static ShopCheck checkOffer(ServerLevel level, ShoppingList list, Offer offer) {
        if (!list.shopNetwork().equals(offer.source().network()) || !list.shopOwner().equals(offer.owner()))
            return WRONG_SHOP;
        return offer.availability(level);
    }

    public static ShopCheck validate(ServerLevel level, ShoppingList list) {
        if (lines(list).isEmpty()) return OK;
        if (lines(list).size() > MAX_LINES) return LIMIT;
        var seen = new HashSet<PurchasedRegisterRef>();
        long goods = 0, money = 0;
        for (var value : lines(list)) {
            var line = ((CompoundTag) value).copy();
            var source = PurchasedRegisterRef.load(line);
            int count = line.getInt("Quantity");
            line.remove("Quantity");
            if (source == null || !seen.add(source) || !list.shopNetwork().equals(source.network()) || count < 1 || count > MAX_QUANTITY) return STALE;
            var offer = source.resolve(level);
            if (offer == null) return STALE;
            var check = checkOffer(level, list, offer);
            if (check != OK) return check;
            if (!line.equals(quote(level.registryAccess(), offer))) return STALE;
            goods += count;
            money += (long) count * offer.amount();
        }
        for (var purchase : list.purchases()) {
            var offers = Offer.at(level, purchase.getValue());
            if (offers.size() != 1 || purchase.getFirst() <= 0) return STALE;
            var offer = offers.get(0);
            var check = checkOffer(level, list, offer);
            if (check != OK) return check;
            if (!tableQuote(level.registryAccess(), offer).equals(tables(list).getCompound(Long.toString(purchase.getValue().asLong())))) return STALE;
            money += (long) purchase.getFirst() * offer.amount();
            for (var item : offer.goods()) goods += (long) purchase.getFirst() * item.count;
            if (goods > Integer.MAX_VALUE || money > Integer.MAX_VALUE) return LIMIT;
        }
        if (money > Integer.MAX_VALUE || goods > Integer.MAX_VALUE) return LIMIT;
        var stock = LogisticsManager.getSummaryOfNetwork(list.shopNetwork(), true);
        return list.bakeEntries(level, null).getFirst().getStacksByCount().stream()
                .allMatch(entry -> entry.count > 0 && stock.getCountOf(entry.stack) >= entry.count) ? OK : OUT_OF_STOCK;
    }
}
