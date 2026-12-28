package com.rexhub.createapparel.client.screen;

import com.rexhub.createapparel.commerce.BagConfiguration;
import com.rexhub.createapparel.commerce.BagSettings;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.rexhub.createapparel.material.FabricColor;
import com.rexhub.createapparel.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

public final class BagScreen extends Screen {
    private static final ResourceLocation PANEL = ResourceLocation.withDefaultNamespace("textures/gui/demo_background.png");
    private static final int PANEL_WIDTH = 214;
    private static final int PANEL_HEIGHT = 140;
    private static final int PREVIEW_SCALE = 5;
    private static final List<FabricColor> COLORS = Arrays.stream(FabricColor.values()).filter(FabricColor::isVanilla).toList();
    private static final List<Integer> SWATCHES = COLORS.stream().map(FabricColor::tintRgb).toList();
    private static final List<Component> COLOR_NAMES = COLORS.stream()
            .map(color -> (Component) Component.translatable(color.translationKey())).toList();

    private final BagConfiguration.Open initial;
    private final SelectionMenu menu = new SelectionMenu();
    private final ButtonValueScroll scroll = new ButtonValueScroll();
    private Button sizeButton, modeButton, designButton, colorButton;
    private int size, color, rare;
    private boolean randomColor;
    private ItemStack preview = ItemStack.EMPTY;
    private final List<Component> sizes = new ArrayList<>();
    private final List<Component> designs = new ArrayList<>();
    private final List<Component> modes = List.of(label("bag_fixed"), label("bag_random"));

    private BagScreen(BagConfiguration.Open data) {
        super(Minecraft.getInstance().level != null && Minecraft.getInstance().level.getBlockState(data.pos()).is(ShoppingBags.RE_BAGGER.get())
                ? ShoppingBags.RE_BAGGER.get().getName() : ShoppingBags.BAGGER.get().getName());
        initial = data;
        size = data.settings().size();
        rare = data.settings().rare();
        randomColor = data.settings().color() < 0;
        color = Math.max(0, data.settings().color());
        sizes.add(label("bag_random"));
        for (String name : ShoppingBags.SIZES) sizes.add(label(name));
        designs.add(label("bag_none"));
        designs.add(label("bag_random"));
        for (String name : BagSettings.LOGOS) designs.add(Component.literal(Character.toUpperCase(name.charAt(0)) + name.substring(1)));
    }

    public static void open(BagConfiguration.Open data) {
        if (data.settings().valid()) Minecraft.getInstance().setScreen(new BagScreen(data));
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("screen.createapparel." + key, args);
    }

    @Override
    protected void init() {
        menu.close();
        scroll.clear();
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        sizeButton = selector(left + 8, top + 18, sizes, () -> size + 1, index -> size = index - 1);
        designButton = selector(left + 8, top + 40, designs, () -> rare, index -> rare = index);
        modeButton = selector(left + 8, top + 62, modes, () -> randomColor ? 1 : 0, index -> randomColor = index == 1);
        colorButton = addRenderableWidget(new ColorButton(left + 8, top + 84, 106, 20,
                button -> menu.open(button, width, height, COLOR_NAMES, SWATCHES, color, this::selectColor),
                () -> randomColor || fixedDesign() ? 0x777777 : SWATCHES.get(color)));
        scroll.bind(colorButton, direction -> selectColor(Math.floorMod(color + direction, COLORS.size())));
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> {
            var settings = new BagSettings(size, randomColor ? -1 : color, rare);
            ModNetwork.configureBags(new BagConfiguration.Save(new BagConfiguration.Open(initial.pos(), settings)));
            onClose();
        }).bounds(left + 8, top + 112, PANEL_WIDTH - 16, 20).build());
        refresh();
    }

    private Button selector(int x, int y, List<Component> values, IntSupplier current, IntConsumer setter) {
        IntConsumer select = index -> {
            setter.accept(index);
            refresh();
        };
        Button button = addRenderableWidget(Button.builder(Component.empty(),
                anchor -> menu.open(anchor, width, height, values, List.of(), current.getAsInt(), select))
                .bounds(x, y, 106, 20).build());
        scroll.bind(button, direction -> select.accept(Math.floorMod(current.getAsInt() + direction, values.size())));
        return button;
    }

    private void selectColor(int index) {
        color = index;
        refresh();
    }

    private boolean fixedDesign() {
        return rare >= BagSettings.FIRST_DESIGN;
    }

    private void refresh() {
        var preset = label("bag_by_design");
        sizeButton.setMessage(label("bag_size", fixedDesign() ? preset : sizes.get(size + 1)));
        designButton.setMessage(label("rare", designs.get(rare)));
        modeButton.setMessage(label("bag_color", fixedDesign() ? preset : modes.get(randomColor ? 1 : 0)));
        sizeButton.active = modeButton.active = !fixedDesign();
        colorButton.active = !fixedDesign() && !randomColor;
        colorButton.setMessage(colorButton.active ? COLOR_NAMES.get(color) : Component.literal("—"));
        int index = fixedDesign() ? BagSettings.NORMAL_COUNT + rare - BagSettings.FIRST_DESIGN
                : (size < 0 ? 1 : size) * 16 + (randomColor ? 0 : color);
        preview = ShoppingBags.ITEMS.get(index).get().getDefaultInstance();
    }

    @Override
    public void render(GuiGraphics gui, int x, int y, float partial) {
        renderBackground(gui, x, y, partial);
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        gui.blit(PANEL, left, top, 0, 0, PANEL_WIDTH - 4, PANEL_HEIGHT - 4);
        gui.blit(PANEL, left + PANEL_WIDTH - 4, top, 244, 0, 4, PANEL_HEIGHT - 4);
        gui.blit(PANEL, left, top + PANEL_HEIGHT - 4, 0, 162, PANEL_WIDTH - 4, 4);
        gui.blit(PANEL, left + PANEL_WIDTH - 4, top + PANEL_HEIGHT - 4, 244, 162, 4, 4);
        gui.drawString(font, title, left + 8, top + 6, 0x404040, false);
        inset(gui, left + 120, top + 18, 86);
        gui.pose().pushPose();
        // GuiGraphics adds 150 units of item depth inside the scaled pose.
        gui.pose().translate(left + 123, top + 21, 150 * (1 - PREVIEW_SCALE));
        gui.pose().scale(PREVIEW_SCALE, PREVIEW_SCALE, PREVIEW_SCALE);
        gui.renderItem(preview, 0, 0);
        gui.pose().popPose();
        for (var widget : renderables) widget.render(gui, x, y, partial);
        menu.render(gui, x, y);
        if (menu.isOpen()) return;
        if (fixedDesign() && (designButton.isHovered() || sizeButton.isHovered() || modeButton.isHovered() || colorButton.isHovered()))
            gui.renderTooltip(font, label("bag_design_hint"), x, y);
        else if (rare == BagSettings.RANDOM_RARE && designButton.isHovered())
            gui.renderTooltip(font, label("bag_rare_hint"), x, y);
    }

    private static void inset(GuiGraphics gui, int x, int y, int side) {
        gui.fill(x, y, x + side, y + side, 0xFF373737);
        gui.fill(x + 1, y + 1, x + side, y + side, 0xFFFFFFFF);
        gui.fill(x + 1, y + 1, x + side - 1, y + side - 1, 0xFF8B8B8B);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return menu.mouseClicked(x, y, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return menu.mouseReleased() || super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double delta) {
        return menu.mouseScrolled(delta) || scroll.mouseScrolled(x, y, delta) || super.mouseScrolled(x, y, horizontal, delta);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return menu.keyPressed(key) || super.keyPressed(key, scanCode, modifiers);
    }

    @Override public boolean isPauseScreen() { return false; }
}
