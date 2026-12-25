package com.rexhub.createapparel.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.rexhub.createapparel.commerce.Offer;
import com.rexhub.createapparel.commerce.ShopList;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.blueprint.BlueprintOverlayRenderer;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

final class ShopTradePreview {
    private Offer offer;
    private ItemStack cost = ItemStack.EMPTY;
    private ItemStack sample = ItemStack.EMPTY;
    private int purchases;
    private boolean available;

    boolean belongsTo(java.util.UUID display) {
        return offer != null && offer.source().displayId().equals(display);
    }

    void clear() {
        offer = null;
    }

    void show(Offer next) {
        if (offer == next) return;
        offer = next;
        var mc = Minecraft.getInstance();
        var goods = next.goods().get(0);
        sample = goods.stack.copyWithCount(goods.count);
        cost = next.payment().copyWithCount(next.amount());
        purchases = 0;
        available = false;
        if (mc.player == null || mc.level == null) return;
        var held = mc.player.getMainHandItem();
        for (int i = 0; i < 9 && !AllItems.SHOPPING_LIST.isIn(held); i++)
            held = mc.player.getInventory().getItem(i);
        var list = AllItems.SHOPPING_LIST.isIn(held) ? ShoppingListItem.getList(held) : null;
        if (list != null) {
            if (!next.owner().equals(list.shopOwner()) || !next.source().network().equals(list.shopNetwork())) return;
            var lines = ShopList.lines(list);
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.getCompound(i);
                if (line.hasUUID("Display") && next.source().displayId().equals(line.getUUID("Display"))
                        && next.source().line() == line.getInt("Line")) purchases += line.getInt("Quantity");
            }
        }
        if (cost.isEmpty() || !(mc.level.getBlockEntity(next.ticker()) instanceof StockTickerBlockEntity ticker)) return;
        if (ticker.getTicksSinceLastUpdate() > 15) ticker.refreshClientStockSnapshot();
        var stock = ticker.getLastClientsideStockSnapshotAsSummary();
        if (stock == null) return;
        int reserved = list == null ? 0 : list.bakeEntries(mc.level, null).getFirst().getCountOf(goods.stack);
        available = stock.getCountOf(goods.stack) - reserved >= goods.count;
    }

    static void slot(GuiGraphics gui, int x, int y, ItemStack item, boolean active) {
        RenderSystem.enableBlend();
        (active ? AllGuiTextures.HOTSLOT_ACTIVE : AllGuiTextures.HOTSLOT).render(gui, x, y);
        if (!item.isEmpty()) BlueprintOverlayRenderer.drawItemStack(gui, Minecraft.getInstance(), x, y, item, null);
        RenderSystem.disableBlend();
    }

    void render(GuiGraphics gui, int center, int y) {
        if (offer == null) return;
        var mc = Minecraft.getInstance();
        TooltipRenderUtil.renderTooltipBackground(gui, center - 38, y + 1, 76, 19, 0, 0x55000000, 0x55000000, 0, 0);
        RenderSystem.enableBlend();
        AllGuiTextures.TRADE_OVERLAY.render(gui, center - 48, y - 19);
        if (purchases > 0) {
            gui.renderItem(AllItems.SHOPPING_LIST.asStack(), center + 20, y - 20);
            gui.drawString(mc.font, Component.literal("x" + purchases), center + 36, y - 16, 0xeeeeee);
        }
        slot(gui, center - 36, y, cost, available);
        RenderSystem.enableBlend();
        (available ? AllGuiTextures.HOTSLOT_ARROW : AllGuiTextures.HOTSLOT_ARROW_BAD).render(gui, center - 10, y + 4);
        slot(gui, center + 15, y, sample, available);
    }
}
