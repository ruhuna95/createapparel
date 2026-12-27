package com.rexhub.createapparel.client.advertisement;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = "createapparel", value = net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class AdvertisementClientEvents {
    private AdvertisementClientEvents() { }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finishFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) PhotoRenderCache.endFrame();
    }

    @SubscribeEvent
    public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        PhotoRenderCache.clear();
    }
}
