package com.rexhub.createapparel.citizen.population;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.client.garment.*;
import com.rexhub.createapparel.entity.*;
import com.rexhub.createapparel.init.ModEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import java.util.*;

@net.neoforged.fml.common.EventBusSubscriber(modid = CreateApparel.MOD_ID, value = Dist.CLIENT)
public final class CitizenRenderClientChecks {
    private static int stage, ticks, total;
    private static volatile boolean ready;
    private static volatile Throwable failure;
    private static final List<Citizen> CITIZENS = new ArrayList<>();
    private static java.util.concurrent.CompletableFuture<Void> reload;
    private static long generation;
    private static LoadoutRenderSnapshot snapshot;
    private static ClientGarmentAssets.ResolvedPart oldPart;
    private static net.minecraft.client.renderer.texture.DynamicTexture oldTexture;
    private static net.minecraft.client.renderer.texture.DynamicTexture previousPage;

    private static void checkPage(Minecraft mc) throws Exception {
        var page = CitizenMaterials.class.getDeclaredField("page");
        var live = CitizenMaterials.class.getDeclaredField("LIVE");
        live.setAccessible(true);
        page.setAccessible(true);
        previousPage = (net.minecraft.client.renderer.texture.DynamicTexture) page.get(null);
        var entries = (Map<?, ?>) live.get(null);
        if (previousPage == null || entries.isEmpty() || entries.size() > 225)
            throw new AssertionError("Invalid material page size " + entries.size());
        var image = Objects.requireNonNull(previousPage.getPixels());
        int bodies = 0, heads = 0;
        for (var pair : entries.entrySet()) {
            var texture = mc.getTextureManager().getTexture((net.minecraft.resources.ResourceLocation) pair.getKey());
            var id = (net.minecraft.resources.ResourceLocation) pair.getKey();
            if (id.getPath().startsWith("dynamic/citizen/")) heads++;
            if (texture instanceof net.minecraft.client.renderer.texture.DynamicTexture dynamic) {
                checkPixels(image, pair.getValue(), Objects.requireNonNull(dynamic.getPixels()));
            } else {
                try (var input = mc.getResourceManager().getResourceOrThrow(id).open();
                     var source = com.mojang.blaze3d.platform.NativeImage.read(input)) {
                    checkPixels(image, pair.getValue(), source);
                    bodies++;
                }
            }
        }
        if (java.util.Arrays.stream(CitizenMaterials.class.getDeclaredFields()).anyMatch(f -> f.getName().equals("HEADS"))
                && (heads == 0 || heads > 128 || bodies < 2 || bodies > 4)) throw new AssertionError("Body/head slots " + bodies + "/" + heads);
        LogUtils.getLogger().info("CITIZEN_MATERIAL_PAGE_PASSED tiles={} body={} heads={} borders=true", entries.size(), bodies, heads);
    }

    private static void checkPixels(com.mojang.blaze3d.platform.NativeImage image, Object tile,
                                    com.mojang.blaze3d.platform.NativeImage src) throws Exception {
        var field = tile.getClass().getDeclaredField("index");
        field.setAccessible(true);
        int index = field.getInt(tile);
        int w = src.getWidth(), h = src.getHeight();
        for (int y = -1; y <= h; y++) for (int x = -1; x <= w; x++)
            if (image.getPixelRGBA(index % 15 * 66 + 1 + x, index / 15 * 66 + 1 + y)
                    != src.getPixelRGBA((x+w)%w, (y+h)%h)) throw new AssertionError("Invalid tile " + index);

    }

    private CitizenRenderClientChecks() { }

    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("apparel.gaugeTest.renderClient") || Boolean.getBoolean("apparel.gaugeTest.displayPerformance")
                || stage == 99) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        try {
            if (failure != null) throw new AssertionError("Render fixture server failed", failure);
            if (++total > 2400) throw new AssertionError("Render QA timed out at stage " + stage);
            if (stage == 0 && mc.screen != null) {
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(6); mc.options.simulationDistance().set(6);
                mc.options.entityDistanceScaling().set(2.0); mc.options.fov().set(70);
                mc.options.bobView().set(false);
                org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720); mc.resizeDisplay();
                stage = 1;
                mc.createWorldOpenFlows().createFreshLevel("citizen-render-" + System.nanoTime(),
                        new net.minecraft.world.level.LevelSettings("Citizen Render QA", net.minecraft.world.level.GameType.CREATIVE, false,
                                net.minecraft.world.Difficulty.PEACEFUL, false, new net.minecraft.world.level.GameRules(),
                                net.minecraft.world.level.WorldDataConfiguration.DEFAULT), new WorldOptions(86, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen());
                return;
            }
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            if (stage == 1) {
                mc.setScreen(null); stage = 2;
                server(() -> {
                    var level = mc.getSingleplayerServer().overworld();
                    level.setDayTime(6000);
                    level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                    player.getAbilities().flying = true; player.onUpdateAbilities();
                    player.connection.teleport(24, -35, -30, 0, 25);
                    for (int i = 0; i < 8; i++) {
                        var citizen = Objects.requireNonNull(ModEntities.CITIZEN.get().create(level));
                        citizen.setUUID(new UUID(86, i)); citizen.setNoAi(true);
                        citizen.moveTo(21 + i % 7, -60, -2, 180, 0);
                        citizen.setBehavior(CitizenBehaviorState.posed(PosePreset.WALKING));
                        citizen.citizenState().loadout().deserializeNBT(com.rexhub.createapparel.TestRegistries.lookup(), EnvelopeRenderClientChecks.outfit(i % 7).serializeNBT(com.rexhub.createapparel.TestRegistries.lookup()));
                        level.addFreshEntity(citizen); citizen.syncState(); CITIZENS.add(citizen);
                    }
                });
                return;
            }
            if (!ready || mc.screen != null) return;
            if (stage == 2) {
                if (clientCitizens().size() < 8 || ++ticks < 40) return;
                EnvelopeRenderClientChecks.run(); CitizenLodClientChecks.run();
                snapshot = new LoadoutRenderSnapshot(CITIZENS.get(0).citizenState().loadout(),
                        CITIZENS.get(0).citizenState().appearance().armProfile(), CITIZENS.get(0).citizenState().appearance().chestProfile());
                oldPart = snapshot.garment(com.rexhub.createapparel.garment.GarmentSlot.TOP).orElseThrow().parts().get(0);
                oldTexture = (net.minecraft.client.renderer.texture.DynamicTexture) mc.getTextureManager().getTexture(snapshot.texture(oldPart));
                if (RenderReferenceChecks.PHASE3) checkPage(mc);
                generation = ClientGarmentAssets.INSTANCE.generation();
                reload = mc.reloadResourcePacks(); stage = 3; return;
            }
            if (stage == 3) {
                if (!reload.isDone()) return;
                reload.join();
                if (previousPage != null && previousPage.getPixels() != null) throw new AssertionError("Old material page retained");
                var next = snapshot.garment(com.rexhub.createapparel.garment.GarmentSlot.TOP).orElseThrow().parts().get(0);
                if (ClientGarmentAssets.INSTANCE.generation() <= generation || next.model() == oldPart.model() || oldTexture.getPixels() != null)
                    throw new AssertionError("Reload retained old geometry or texture pixels");
                snapshot.texture(next);
                EnvelopeRenderClientChecks.run(); CitizenLodClientChecks.run(); RenderReferenceChecks.finish();
                LogUtils.getLogger().info("CITIZEN_RENDER_RELOAD_PASSED geometryReplaced=true oldNativeImageClosed=true");
                server(() -> mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).connection.teleport(24, -58, -10, 0, 5));
                stage = 4; ticks = 0; return;
            }
            if (stage == 4 && CitizenRenderWorldChecks.tick(CITIZENS)) {
                LogUtils.getLogger().info("CITIZEN_RENDER_CLIENT_PASSED images=true resourceReload=true movement=true mirror=true chunks=true");
                stage = 99; mc.stop();
            }
        } catch (Throwable exception) {
            stage = 99; LogUtils.getLogger().error("CITIZEN_RENDER_CLIENT_FAILED", exception); mc.stop();
        }
    }

    static List<Citizen> clientCitizens() {
        var result = new ArrayList<Citizen>();
        for (var entity : Minecraft.getInstance().level.entitiesForRendering()) if (entity instanceof Citizen citizen) result.add(citizen);
        return result;
    }

    private static void server(Runnable action) {
        ready = false;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable exception) { failure = exception; } finally { ready = true; }
        });
    }
}
