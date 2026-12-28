package com.rexhub.createapparel.client.screen;

import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.commerce.Offer;
import com.rexhub.createapparel.commerce.SalesDisplay;
import com.rexhub.createapparel.commerce.ShopInteraction;
import com.rexhub.createapparel.commerce.ShopInteraction.Action;
import com.rexhub.createapparel.commerce.ShopList;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class ShopScreen extends Screen {
    private final SalesDisplay display;
    private final Supplier<BlockPos> position;
    private BlockPos lastPosition;
    private int revision;
    private final boolean admin, rack;
    private final BooleanSupplier reachable;
    private final ShopTradePreview trade = new ShopTradePreview();
    private Offer pressed;
    private int heldTicks;
    private final ShopCards cards = new ShopCards();
    private List<Offer> entries = List.of();
    private int left, top, rows, scroll;
    private static final int SIZE = ShopCards.SIZE;
    private static final Component BUY_HINT = Component.translatable("screen.createapparel.buy");
    private int buyHintY;

    private ShopScreen(SalesDisplay display, Supplier<BlockPos> position, BooleanSupplier reachable, ShopInteraction.Open packet) {
        super(Component.translatable(packet.rack() ? "block.createapparel.clothing_rack" : "screen.createapparel.shop"));
        this.display = display;
        this.position = position;
        this.reachable = reachable;
        admin = packet.admin();
        rack = packet.rack();
    }

    public static void open(ShopInteraction.Open packet) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var ref = PurchasedRegisterRef.load(packet.source());
        if (level == null || ref == null || mc.player == null || !ref.dimension().equals(level.dimension().location())) return;
        var pos = ref.lastKnownPos();
        if (packet.rack() && level.getBlockEntity(pos) instanceof ClothingRackBlockEntity rack)
            mc.setScreen(new ShopScreen(rack.display(), rack::getBlockPos,
                    () -> !rack.isRemoved() && mc.player != null && ShopInteraction.inReach(mc.player, ShopInteraction.rackBounds(pos)), packet));
        else for (var model : level.getEntitiesOfClass(Mannequin.class, new AABB(pos).inflate(1))) {
            if (model.getUUID().equals(ref.displayId())) mc.setScreen(new ShopScreen(model.mannequinState().display(), model::blockPosition,
                    () -> !model.isRemoved() && mc.player != null && ShopInteraction.inReach(mc.player, model.getBoundingBox()), packet));
        }
    }

    @Override protected void init() {
        refresh();
        pressed = null;
        boolean abovePose = admin && !rack && width - font.width(BUY_HINT) < 252;
        buyHintY = height - (abovePose ? 44 : 19);
        rows = Math.min((entries.size() + 2) / 3, Math.max(1, (buyHintY - 76) / SIZE));
        left = (width - SIZE * Math.min(3, entries.size())) / 2;
        top = Math.max(68, (height - rows * SIZE) / 2);
        scroll = Math.min(scroll, Math.max(0, (entries.size() + 2) / 3 - rows));
        if (admin && !rack) addRenderableWidget(Button.builder(Component.translatable("screen.createapparel.pose"),
                b -> send(0, Action.NEXT_POSE, 0)).bounds(width - 118, height - 28, 110, 20).build());
    }

    private void refresh() {
        trade.clear();
        var pos = position.get();
        if (revision == display.revision() && pos.equals(lastPosition)) return;
        revision = display.revision();
        lastPosition = pos.immutable();
        entries = display.offers(minecraft.level.registryAccess(), pos).stream().sorted(Comparator.comparingInt(o -> o.source().line())).toList();
        cards.clear();
        pressed = null;
    }

    @Override public void tick() {
        if (!reachable.getAsBoolean()) {
            onClose();
            return;
        }
        refresh();
        if (entries.isEmpty()) onClose();
        else if (pressed != null && !pressed.payment().isEmpty() && ++heldTicks >= ShopPriceScreen.HOLD_TICKS && minecraft != null) {
            var offer = pressed;
            pressed = null;
            minecraft.setScreen(new ShopPriceScreen(offer, this));
        }
    }
    @Override public boolean isPauseScreen() { return false; }

    private int hit(double x, double y) {
        if (x < left || x >= left + 3 * SIZE || y < top || y >= top + rows * SIZE) return -1;
        int index = (scroll + (int) (y - top) / SIZE) * 3 + (int) (x - left) / SIZE;
        return index < entries.size() ? index : -1;
    }

    private boolean price(double x, double y) {
        if (hit(x, y) < 0) return false;
        double u = (x - left) % SIZE, v = (y - top) % SIZE;
        return ShopCards.onPrice(u, v);
    }
    private void send(int index, int action, int value) {
        if (index >= 0 && index < entries.size())
            ModNetwork.shop(new Action(ShopList.quote(net.minecraft.client.Minecraft.getInstance().level.registryAccess(), entries.get(index)), action, value));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        int index = hit(x, y);
        if (index < 0) return super.mouseClicked(x, y, button);
        if (price(x, y)) {
            if (admin && minecraft != null && minecraft.options.keyUse.matchesMouse(button)) {
                pressed = entries.get(index);
                heldTicks = 0;
            }
        } else if (button == 0 || button == 1) send(index, button == 0 ? Action.ADD_ONE : Action.REMOVE_ONE, 0);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (pressed != null && minecraft != null && minecraft.options.keyUse.matchesMouse(button)) {
            if (price(x, y) && entries.get(hit(x, y)).source().equals(pressed.source()))
                ModNetwork.shop(new Action(ShopList.quote(net.minecraft.client.Minecraft.getInstance().level.registryAccess(), pressed), Action.SET_FROM_HAND, 0));
            pressed = null;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double delta) {
        if (delta == 0 || pressed != null) return true;
        int direction = delta > 0 ? 1 : -1;
        if (admin && hit(x, y) >= 0 && price(x, y)) send(hit(x, y), Action.ADJUST_AMOUNT, direction);
        else scroll = Math.max(0, Math.min(scroll - direction, (entries.size() + 2) / 3 - rows));
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (admin && key >= 49 && key <= 57 && minecraft != null) {
            var window = minecraft.getWindow();
            double x = minecraft.mouseHandler.xpos() * width / window.getScreenWidth();
            double y = minecraft.mouseHandler.ypos() * height / window.getScreenHeight();
            if (price(x, y)) send(hit(x, y), Action.SET_FROM_HOTBAR, key - 49);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public void render(GuiGraphics gui, int mx, int my, float partial) {
        renderBackground(gui, mx, my, partial);
        gui.drawCenteredString(font, title, width / 2, top - 16, 0xffffff);
        int hoveredIndex = hit(mx, my);
        boolean onPrice = price(mx, my);
        if (hoveredIndex >= 0) trade.show(entries.get(hoveredIndex));
        else trade.clear();
        if (pressed != null && (!onPrice || !entries.get(hoveredIndex).source().equals(pressed.source()))) pressed = null;
        int tipY = top + rows * SIZE + 8;
        boolean shortcuts = onPrice && admin && hasShiftDown();
        int tipHeight = shortcuts ? 48 : 36;
        if (tipY + tipHeight > height - (admin && !rack ? 32 : 0)) tipY = top - tipHeight - 18;
        if (!onPrice || tipY > top) trade.render(gui, width / 2, top - 46);
        for (int i = 0; i < rows * 3 && i + scroll * 3 < entries.size(); i++) {
            int x = left + i % 3 * SIZE, y = top + i / 3 * SIZE;
            var offer = entries.get(i + scroll * 3);
            boolean hovered = hoveredIndex == i + scroll * 3;
            cards.draw(gui, x, y, offer, hovered, hovered && onPrice);
        }
        for (var widget : renderables) widget.render(gui, mx, my, partial);
        if (hoveredIndex < 0) return;
        var selected = entries.get(hoveredIndex);
        if (onPrice) {
            ShopPriceTag.tip(gui, selected, tipY, admin);
            if (shortcuts)
                gui.drawCenteredString(font, Component.translatable("screen.createapparel.price"), width / 2, tipY + 35, 0xFFFFFF);
        } else {
            int x = (width - font.width(BUY_HINT)) / 2;
            gui.fill(x - 4, buyHintY - 3, width - x + 4, buyHintY + font.lineHeight + 3, 0x99000000);
            gui.drawCenteredString(font, BUY_HINT, width / 2, buyHintY, 0xFFFFFF);
        }
    }
}
