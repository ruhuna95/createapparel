package com.rexhub.createapparel.client.screen;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.apparel.ArmorVisibilitySlot;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.network.ArmorVisibilityPacket;
import com.rexhub.createapparel.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Arrays;

@net.neoforged.fml.common.EventBusSubscriber(modid = CreateApparel.MOD_ID, value = Dist.CLIENT)
public final class ArmorVisibilityButtons {
    private static final String CURIOS_SCREEN = "top.theillusivec4.curios.client.gui.CuriosScreen";
    private static final Component TOOLTIP = Component.translatable("gui.createapparel.toggle_armor");
    private static final ArmorVisibilitySlot[] PARTS = ArmorVisibilitySlot.values();
    private static final int[] MENU_INDICES = new int[PARTS.length];
    private static final Slot[] SLOTS = new Slot[PARTS.length];
    private static final int OFFSET_X = 11;
    private static final int OFFSET_Y = -3;
    private static final int SIZE = 8;
    private static AbstractContainerScreen<?> owner;
    private static boolean rendered;
    private static boolean hovered;
    private static boolean pressed;

    private ArmorVisibilityButtons() {
    }

    private static boolean enabled(AbstractContainerScreen<?> screen) {
        if (screen.getClass() == CreativeModeInventoryScreen.class) {
            if (!((CreativeModeInventoryScreen) screen).isInventoryOpen()) return false;
        } else if (screen.getClass() != InventoryScreen.class && !screen.getClass().getName().equals(CURIOS_SCREEN)) {
            return false;
        }
        var player = Minecraft.getInstance().player;
        return player != null && ModConfigs.CLIENT.armorVisibilityToggle.get()
                && ClientApparelInventories.snapshot(player).wearingGarments();
    }

    private static void findSlots(AbstractContainerScreen<?> screen, Inventory inventory) {
        var slots = screen.getMenu().slots;
        if (owner == screen) {
            boolean valid = true;
            for (int i = 0; i < SLOTS.length; i++) {
                int index = MENU_INDICES[i];
                if (SLOTS[i] != null && (index >= slots.size() || slots.get(index) != SLOTS[i])) {
                    valid = false;
                    break;
                }
            }
            if (valid) return;
        }
        owner = screen;
        Arrays.fill(SLOTS, null);
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (slot.container != inventory) continue;
            for (ArmorVisibilitySlot part : PARTS) {
                if (slot.getSlotIndex() == part.equipmentSlot().getIndex(Inventory.INVENTORY_SIZE)) {
                    MENU_INDICES[part.ordinal()] = i;
                    SLOTS[part.ordinal()] = slot;
                    break;
                }
            }
        }
    }

    @SubscribeEvent
    public static void beforeRender(ScreenEvent.Render.Pre event) {
        rendered = false;
        hovered = false;
    }

    @SubscribeEvent
    public static void foreground(ContainerScreenEvent.Render.Foreground event) {
        var screen = event.getContainerScreen();
        if (!enabled(screen)) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        findSlots(screen, player.getInventory());
        var snapshot = ClientApparelInventories.snapshot(player);
        var graphics = event.getGuiGraphics();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 250);
        for (ArmorVisibilitySlot part : PARTS) {
            Slot slot = SLOTS[part.ordinal()];
            if (slot != null && slot.isActive()) {
                draw(graphics, slot.x + OFFSET_X, slot.y + OFFSET_Y, !snapshot.armorHidden(part.equipmentSlot()));
            }
        }
        graphics.pose().popPose();
        rendered = true;
        hovered = hit(screen, event.getMouseX(), event.getMouseY()) != null;
    }

    private static void draw(GuiGraphics graphics, int x, int y, boolean visible) {
        int border = 0xff212121;
        int center = visible ? 0xffc6c6c6 : 0xff555555;
        int highlight = visible ? 0xffffffff : 0xff767676;
        int shadow = visible ? 0xff939393 : 0xff373737;
        graphics.fill(x + 1, y + 2, x + 7, y + 6, border);
        graphics.fill(x + 2, y + 1, x + 6, y + 7, border);
        graphics.fill(x + 2, y + 2, x + 6, y + 6, center);
        graphics.fill(x + 2, y + 2, x + 5, y + 3, highlight);
        graphics.fill(x + 2, y + 3, x + 3, y + 5, highlight);
        graphics.fill(x + 3, y + 5, x + 6, y + 6, shadow);
        graphics.fill(x + 5, y + 3, x + 6, y + 5, shadow);
    }

    @Nullable
    private static ArmorVisibilitySlot hit(AbstractContainerScreen<?> screen, double x, double y) {
        x -= screen.getGuiLeft() + OFFSET_X;
        y -= screen.getGuiTop() + OFFSET_Y;
        for (ArmorVisibilitySlot part : PARTS) {
            Slot slot = SLOTS[part.ordinal()];
            if (slot != null && slot.isActive() && x >= slot.x && x < slot.x + SIZE
                    && y >= slot.y && y < slot.y + SIZE) return part;
        }
        return null;
    }

    @SubscribeEvent
    public static void suppressItemTooltip(RenderTooltipEvent.Pre event) {
        if (hovered && !event.getItemStack().isEmpty()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tooltip(ScreenEvent.Render.Post event) {
        if (hovered && event.getScreen() == owner) {
            hovered = false;
            event.getGuiGraphics().renderTooltip(Minecraft.getInstance().font, TOOLTIP, event.getMouseX(), event.getMouseY());
        }
    }

    @SubscribeEvent
    public static void click(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != 0 || !rendered || owner == null || event.getScreen() != owner || !enabled(owner)) return;
        var part = hit(owner, event.getMouseX(), event.getMouseY());
        var minecraft = Minecraft.getInstance();
        if (part == null || minecraft.player == null) return;
        event.setCanceled(true);
        pressed = true;
        var snapshot = ClientApparelInventories.snapshot(minecraft.player);
        boolean visible = snapshot.armorHidden(part.equipmentSlot());
        snapshot.predictArmorVisibility(part, visible);
        ModNetwork.updateArmorVisibility(new ArmorVisibilityPacket(part, visible));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @SubscribeEvent
    public static void release(ScreenEvent.MouseButtonReleased.Pre event) {
        if (pressed && event.getButton() == 0) {
            pressed = false;
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void close(ScreenEvent.Closing event) {
        if (event.getScreen() != owner) return;
        owner = null;
        Arrays.fill(SLOTS, null);
        rendered = hovered = pressed = false;
    }
}
