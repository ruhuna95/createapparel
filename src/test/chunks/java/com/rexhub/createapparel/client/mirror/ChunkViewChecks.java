package com.rexhub.createapparel.client.mirror;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.client.citizen.ClientDistrictTerritory;
import com.rexhub.createapparel.client.citizen.ClientGaugeView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

import java.util.Map;

@net.neoforged.fml.common.EventBusSubscriber(modid = CreateApparel.MOD_ID, value = Dist.CLIENT)
public final class ChunkViewChecks {
    private static long loads, unloads;

    private ChunkViewChecks() { }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void load(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel) loads++;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void unload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) unloads++;
    }

    public static boolean sawUnload() { return unloads > 0; }

    public static void verify(Minecraft mc) throws ReflectiveOperationException {
        var manager = MirrorRenderManager.INSTANCE;
        long revision = MirrorClientEvents.chunks();
        if (loads == 0 || revision != loads + unloads) throw new AssertionError("Client chunk count " + revision + "/" + loads + "/" + unloads);
        if ((long) field(field(manager, "occlusion"), "chunks") != revision) throw new AssertionError("Mirror revision pending");
        var textures = (Map<?, ?>) field(field(manager, "mainView"), "textures");
        int captures = 0;
        for (var cache : textures.values()) if (field(cache, "target") != null && (long) field(cache, "updated") > 0) captures++;
        if (captures == 0) throw new AssertionError("Mirror capture pending");

        var member = ClientGaugeView.class.getDeclaredField("territory");
        member.setAccessible(true);
        var territory = (ClientDistrictTerritory) member.get(null);
        int vertices;
        try (var storage = new com.mojang.blaze3d.vertex.ByteBufferBuilder(4096)) {
            var buffer = new BufferBuilder(storage, VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
            territory.render(buffer, new PoseStack().last(), mc.player.getY(), mc.gameRenderer.getMainCamera().getPosition());
            try (var lines = buffer.build()) {
                vertices = lines == null ? 0 : lines.drawState().vertexCount();
            }
        }
        if (vertices == 0) throw new AssertionError("District boundary pending");

        var proto = new ProtoChunk(new ChunkPos(mc.player.blockPosition()), UpgradeData.EMPTY, mc.level,
                mc.level.registryAccess().registryOrThrow(Registries.BIOME), null);
        var load = new ChunkEvent.Load(proto, false);
        var unload = new ChunkEvent.Unload(proto);
        if (load.getLevel() != null || unload.getLevel() != null) throw new AssertionError("Expected level-less events");
        MirrorClientEvents.loadChunk(load);
        MirrorClientEvents.unloadChunk(unload);
        ClientGaugeView.loadChunk(load);
        ClientGaugeView.unloadChunk(unload);
        ClientGaugeView.unloadLevel(new LevelEvent.Unload(null));
        if (revision != MirrorClientEvents.chunks() || territory != member.get(null) || (long) field(territory, "builtRevision") < 0)
            throw new AssertionError("Level-less event changed client state");
        LogUtils.getLogger().info("CHUNK_VIEW_OK loads={} unloads={} revision={} mirrors={} districtVertices={}",
                loads, unloads, revision, captures, vertices);
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        var member = owner.getClass().getDeclaredField(name);
        member.setAccessible(true);
        return member.get(owner);
    }
}
