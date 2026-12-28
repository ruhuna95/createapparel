package com.rexhub.createapparel.multiplayer;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import com.rexhub.createapparel.client.citizen.ClientRouteView;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.menu.WardrobeMenu;
import com.rexhub.createapparel.network.ModNetwork;
import com.rexhub.createapparel.network.WardrobeActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.ClientHooks;
import com.rexhub.createapparel.apparel.ArmorVisibilitySlot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

import java.nio.file.Files;

@net.neoforged.fml.common.EventBusSubscriber(modid = CreateApparel.MOD_ID, value = Dist.CLIENT)
public final class MultiplayerClientChecks {
    private static long started;
    private static int ticks, actionStage = -1, acknowledged = -1;
    private static int loginRetries;
    private static boolean done;
    private static net.minecraft.client.player.LocalPlayer beforeDeath;
    private static String waiting = "login";

    private MultiplayerClientChecks() { }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var role = System.getProperty("apparel.multiplayer.role");
        if (role == null || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (started == 0) {
                started = System.nanoTime();
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(2); mc.options.simulationDistance().set(5);
                mc.options.framerateLimit().set(30);
            }
            MultiplayerProbe.require(System.nanoTime() - started < 900_000_000_000L, "Multiplayer client timeout: " + waiting);
            MultiplayerProbe.require(!MultiplayerProbe.marked("server-failed"), "Dedicated server failed");
            if (++ticks % 5 != 0 || mc.getOverlay() != null) return;
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen onboarding) {
                onboarding.onClose();
                return;
            }
            if (mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen && acknowledged < 0) {
                MultiplayerProbe.require(++loginRetries <= 3, "Client login failed after three retries");
                var address = System.getProperty("apparel.multiplayer.address");
                LogUtils.getLogger().warn("MULTIPLAYER_LOGIN_RETRY role={} attempt={}", role, loginRetries);
                net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), mc,
                        net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address),
                        new net.minecraft.client.multiplayer.ServerData("Apparel QA", address, net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null);
                return;
            }
            if (ticks % 200 == 0 && mc.player == null) {
                LogUtils.getLogger().info("MULTIPLAYER_LOGIN_WAIT role={} screen={} connection={}", role,
                        mc.screen == null ? "none" : mc.screen.getClass().getName(), mc.getConnection() != null);
                try (var screenshot = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    screenshot.writeToFile(MultiplayerProbe.ROOT.resolve(role + "-login.png"));
                }
            }
            if (!Files.isRegularFile(MultiplayerProbe.file("plan.nbt"))) return;
            var plan = NbtIo.readCompressed(MultiplayerProbe.file("plan.nbt"), net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            int stage = plan.getInt("Stage");
            if (stage == 30) {
                MultiplayerProbe.mark(role + "-passed", "real client completed " + MultiplayerProbe.SESSION);
                done = true; LogUtils.getLogger().info("MULTIPLAYER_CLIENT_PASSED role={} session={}", role, MultiplayerProbe.SESSION);
                mc.stop(); return;
            }
            if (mc.player == null || mc.level == null || acknowledged == stage) return;
            if (mc.player.isDeadOrDying()) { mc.player.respawn(); return; }
            if (stage == 2 && actionStage != stage) {
                if (!(mc.player.containerMenu instanceof WardrobeMenu)) return;
                ModNetwork.updateWardrobe(WardrobeActionPacket.style(GarmentSlot.TOP, "sleeves", "rolled"));
                actionStage = stage;
            }
            try {
                verify(mc, plan);
                if (stage == 10 || stage == 20) com.rexhub.createapparel.client.mirror.ChunkViewChecks.verify(mc);
            } catch (AssertionError pending) {
                waiting = "stage=" + stage + " " + pending.getMessage();
                if (ticks % 200 == 0) LogUtils.getLogger().info("MULTIPLAYER_CLIENT_WAIT role={} {}", role, waiting);
                return;
            }
            if (stage == 1 && actionStage != stage) {
                if (!clickArmorButton(mc, role)) return;
                actionStage = stage;
            }
            if (stage == 11 || (stage == 12 || stage == 13) && role.equals("A")) {
                if (actionStage != stage) {
                    mc.getToasts().clear();
                    actionStage = stage;
                    return;
                }
                if (stage == 11 && Boolean.getBoolean("apparel.multiplayer.animations"))
                    MultiplayerAnimationChecks.run(mc, role);
                String label = stage == 11 ? "armor" : stage == 12 ? "inventory-only" : "glasses";
                try (var screenshot = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    screenshot.writeToFile(MultiplayerProbe.ROOT.resolve(role + "-" + label + ".png"));
                }
                if (stage == 12) {
                    var screen = (InventoryScreen) mc.screen;
                    var slot = screen.getMenu().getSlot(6);
                    MultiplayerProbe.require(!ClientHooks.onScreenMouseClickedPre(screen,
                            screen.getGuiLeft() + slot.x + 13, screen.getGuiTop() + slot.y + 1, 0), "No hidden hitbox");
                }
                if (stage == 13 || role.equals("B")) mc.setScreen(null);
            }
            if(stage>=41 && stage<=43) {
                if(role.equals("A") && stage<43) {
                    if(!MultiplayerProbe.marked("B-stage-"+stage)
                            || !(mc.player.containerMenu instanceof com.rexhub.createapparel.menu.MannequinMenu menu)) return;
                    ModNetwork.updateMannequin(com.rexhub.createapparel.network.MannequinActionPacket.style(
                            menu.containerId,GarmentSlot.TOP,"sleeves",stage==41?"rolled":"normal"));
                }
                if(role.equals("B") && !SleeveImages.check(mc,plan.getCompound("Fixture").getUUID("Mannequin"),stage)) return;
            }
            MultiplayerProbe.mark(role + "-stage-" + stage, plan.getString("Name"));
            if (stage == 4) beforeDeath = mc.player;
            acknowledged = stage;
            LogUtils.getLogger().info("MULTIPLAYER_CLIENT_STAGE_PASSED role={} stage={} name={}", role, stage, plan.getString("Name"));
        } catch (Throwable failure) {
            done = true;
            LogUtils.getLogger().error("MULTIPLAYER_CLIENT_FAILED role={}", role, failure);
            try { MultiplayerProbe.mark(role + "-failed", failure.toString()); } catch (java.io.IOException ignored) { }
            mc.stop();
        }
    }

    private static boolean clickArmorButton(Minecraft mc, String role) {
        var player = java.util.Objects.requireNonNull(mc.player);
        if (!(mc.screen instanceof InventoryScreen || mc.screen instanceof CreativeModeInventoryScreen)) {
            mc.setScreen(new InventoryScreen(player));
            return false;
        }
        var screen = (AbstractContainerScreen<?>) mc.screen;
        if (screen instanceof CreativeModeInventoryScreen creative && !creative.isInventoryOpen()) {
            int x = creative.getGuiLeft() + creative.getXSize() - 12;
            int y = creative.getGuiTop() + creative.getYSize() + 12;
            creative.mouseClicked(x, y, 0);
            creative.mouseReleased(x, y, 0);
            MultiplayerProbe.require(creative.isInventoryOpen(), "Creative equipment tab");
            return false;
        }
        var part = role.equals("A") ? ArmorVisibilitySlot.CHESTPLATE : ArmorVisibilitySlot.BOOTS;
        var slot = screen.getMenu().slots.stream().filter(s -> s.container == player.getInventory()
                && s.getSlotIndex() == part.equipmentSlot().getIndex(Inventory.INVENTORY_SIZE)).findFirst().orElseThrow();
        int x = screen.getGuiLeft() + slot.x + 13;
        int y = screen.getGuiTop() + slot.y + 1;
        var stack = slot.getItem().copy();
        com.rexhub.createapparel.client.apparel.ArmorSnapshotChecks.verify();
        var enabled = com.rexhub.createapparel.config.ModConfigs.CLIENT.armorVisibilityToggle;
        enabled.set(false);
        try {
            MultiplayerProbe.require(!ClientHooks.onScreenMouseClickedPre(screen, x, y, 0), "Disabled button");
        } finally {
            enabled.set(true);
        }
        MultiplayerProbe.require(!ClientHooks.onScreenMouseClickedPre(screen, x - 10, y, 0), "Slot outside button");
        MultiplayerProbe.require(ClientHooks.onScreenMouseClickedPre(screen, x, y, 0), "Armor button press");
        MultiplayerProbe.require(ClientHooks.onScreenMouseReleasedPre(screen, x, y, 0), "Armor button release");
        MultiplayerProbe.require(!ClientApparelInventories.snapshot(player).armorHidden(part.equipmentSlot())
                && ItemStack.matches(stack, slot.getItem()), "Immediate update without moving armor");
        return true;
    }

    private static void verify(Minecraft mc, CompoundTag plan) {
        var level = java.util.Objects.requireNonNull(mc.level);
        var local = java.util.Objects.requireNonNull(mc.player);
        if (plan.getInt("Stage") == 5) {
            MultiplayerProbe.require(beforeDeath != null && local != beforeDeath, "Waiting for a new player object after death");
        }
        var players = plan.getList("Players", CompoundTag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            var expected = players.getCompound(i);
            if (expected.getUUID("Id").equals(local.getUUID())) MultiplayerProbe.require(
                    expected.getString("Dimension").equals(level.dimension().location().toString()), "Local dimension has not synchronized");
            if (!expected.getString("Dimension").equals(level.dimension().location().toString())) {
                MultiplayerProbe.require(level.getPlayerByUUID(expected.getUUID("Id")) == null, "Other dimension player remains tracked");
                continue;
            }
            var player = level.getPlayerByUUID(expected.getUUID("Id"));
            MultiplayerProbe.require(player != null && !player.isDeadOrDying(), "Player is not tracked or alive");
            var top = ItemStack.parseOptional(mc.level.registryAccess(), expected.getCompound("Top"));
            if (plan.getInt("Stage") != 1) {
                var snapshot = ClientApparelInventories.snapshot(player);
                MultiplayerProbe.require(snapshot.armProfile().name().equals(expected.getString("Arms"))
                        && snapshot.chestProfile().name().equals(expected.getString("Chest"))
                        && snapshot.skinTone().name().equals(expected.getString("Tone")), "Body profile mismatch " + player.getName().getString());
                boolean inventoryOnly = plan.getInt("Stage") == 12 && top.isEmpty();
                boolean glassesOnly = plan.getInt("Stage") == 13 && top.isEmpty();
                MultiplayerProbe.require(snapshot.wearingGarments() != inventoryOnly && snapshot.bodyMode() != glassesOnly,
                        "Check forceSkin and glasses independently");
                for (var part : ArmorVisibilitySlot.values()) {
                    MultiplayerProbe.require(snapshot.armorHidden(part.equipmentSlot()) == (!inventoryOnly && !part.visible(expected.getInt("Armor"))),
                            "Armor sync mismatch " + part);
                }
            }
            MultiplayerProbe.require(ItemStack.matches(ClientApparelInventories.getStack(player, GarmentSlot.TOP), top), "Apparel item mismatch");
            MultiplayerProbe.require(expected.getString("Sleeves").equals(ClientApparelInventories.styleState(player, GarmentSlot.TOP).styles().getOrDefault("sleeves", "")), "Apparel style mismatch");
        }
        if (!plan.getBoolean("Fixtures")) {
            MultiplayerProbe.require(level.getChunkSource().getChunk(MultiplayerServerChecks.BASE.getX() >> 4,
                    MultiplayerServerChecks.BASE.getZ() >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null,
                    "Client still holds the old fixture chunk");
            return;
        }
        if (!level.dimension().equals(Level.OVERWORLD)) return;
        var expected = plan.getCompound("Fixture");
        for (var entry : java.util.Map.of("Hanger", MultiplayerServerChecks.HANGER, "Rack", MultiplayerServerChecks.RACK).entrySet()) {
            var block = level.getBlockEntity(entry.getValue());
            MultiplayerProbe.require(block != null && block.getUpdateTag(com.rexhub.createapparel.TestRegistries.lookup()).equals(expected.getCompound(entry.getKey())), entry.getKey() + " BlockEntity mismatch");
        }
        var loom = level.getBlockState(MultiplayerServerChecks.LOOM);
        MultiplayerProbe.require(loom.hasProperty(com.rexhub.createapparel.block.LoomBlock.THREAD_VISIBLE)
                && loom.getValue(com.rexhub.createapparel.block.LoomBlock.THREAD_VISIBLE) == expected.getBoolean("Thread"), "Loom thread visibility mismatch");
        Citizen citizen = null;
        Mannequin mannequin = null;
        for (var entity : level.entitiesForRendering()) {
            if (entity.getUUID().equals(expected.getUUID("Citizen")) && entity instanceof Citizen found) citizen = found;
            if (entity.getUUID().equals(expected.getUUID("Mannequin")) && entity instanceof Mannequin found) mannequin = found;
        }
        MultiplayerProbe.require(citizen != null && mannequin != null, "Display entities are not tracked");
        MultiplayerProbe.require(ItemStack.matches(citizen.citizenState().loadout().getStack(GarmentSlot.TOP), com.rexhub.createapparel.item.ItemData.load(mc.level.registryAccess(), expected.getCompound("CitizenTop")))
                && citizen.citizenState().age().name().equals(expected.getString("CitizenAge")), "Citizen equipment or age mismatch");
        MultiplayerProbe.require(mannequin.mannequinState().serializeNBT(com.rexhub.createapparel.TestRegistries.lookup()).equals(expected.getCompound("MannequinState")), "Mannequin state mismatch");
        var nodes = expected.getList("Nodes", CompoundTag.TAG_COMPOUND);
        MultiplayerProbe.require(ClientRouteView.nodes().size() == 3 && ClientRouteView.edges().size() == 2, "Route snapshot size mismatch");
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.getCompound(i);
            MultiplayerProbe.require(ClientRouteView.nodes().stream().anyMatch(actual -> actual.id().equals(node.getUUID("Id"))
                    && actual.type().name().equals(node.getString("Type"))), "Route marker identity or type mismatch");
        }
    }
}
