package com.rexhub.createapparel.client.mirror;

import com.rexhub.createapparel.client.citizen.ClientGaugeView;
import com.rexhub.createapparel.client.renderer.GaugeWireRouter;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientChunkSubscriptionsTest {
    @Test void clientCachesOnlySubscribeToChunkLoadAndUnload() {
        for (var handler : List.of(MirrorClientEvents.class, ClientGaugeView.class, GaugeWireRouter.class)) {
            var subscriptions = new ArrayList<Class<?>>();
            for (var method : handler.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(SubscribeEvent.class)) continue;
                var type = method.getParameterTypes()[0];
                if (ChunkEvent.class.isAssignableFrom(type) || type.isAssignableFrom(ChunkEvent.class))
                    subscriptions.add(type);
            }
            assertEquals(Set.of(ChunkEvent.Load.class, ChunkEvent.Unload.class), Set.copyOf(subscriptions), handler.getName());
            assertEquals(2, subscriptions.size(), handler.getName());
        }
    }
}
