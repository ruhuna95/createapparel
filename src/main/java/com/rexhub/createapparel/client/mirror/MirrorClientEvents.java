package com.rexhub.createapparel.client.mirror;

import com.rexhub.createapparel.CreateApparel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CreateApparel.MOD_ID, value = Dist.CLIENT)
public final class MirrorClientEvents {
    private static final java.util.concurrent.atomic.AtomicLong CHUNKS = new java.util.concurrent.atomic.AtomicLong();

    private MirrorClientEvents() { }

    static long chunks() { return CHUNKS.get(); }

    @SubscribeEvent
    public static void chunkChanged(ChunkEvent event) {
        if (event.getLevel().isClientSide() && (event instanceof ChunkEvent.Load || event instanceof ChunkEvent.Unload))
            CHUNKS.incrementAndGet();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { MirrorRenderManager.INSTANCE.reset(); }
}
