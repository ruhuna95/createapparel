package com.rexhub.createapparel.client.advertisement;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

@net.neoforged.fml.common.EventBusSubscriber(modid = "createapparel", value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class AdvertisementClientEvents {
    private AdvertisementClientEvents() { }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finishFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        PhotoRenderCache.endFrame();
    }

    @SubscribeEvent
    public static void logout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        PhotoRenderCache.clear();
    }
}
