package com.rexhub.createapparel.citizen.population;

import com.rexhub.createapparel.client.mirror.MirrorRenderManager;
import net.minecraft.client.Minecraft;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

final class MirrorReloadChecks {
    private static Object first, second;
    private static CompletableFuture<Void> reload;
    private static boolean reloaded, departed, restored;

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        var f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static Object sampled() throws ReflectiveOperationException {
        var view = field(MirrorRenderManager.INSTANCE,"mainView");
        var caches = (Map<?,?>)field(view,"textures");
        for (var cache : caches.values()) {
            var samples = field(cache,"samples");
            if ((boolean)field(cache,"ready") && (int)field(samples,"query") != 0) return samples;
        }
        throw new AssertionError("Expected a published reflection with a visibility query");
    }

    static void tick(Minecraft mc, int elapsed) throws ReflectiveOperationException {
        if (elapsed == 80) {
            reloaded = departed = restored = false;
            first = sampled();
            reload = mc.reloadResourcePacks();
        }
        if (elapsed == 160) {
            if (!reload.isDone()) throw new AssertionError("Reload incomplete");
            reload.join();
            second = sampled();
            reloaded = second != first && (int)field(first,"query") == 0;
            if (!reloaded) throw new AssertionError("Stale query after reload");
            teleport(mc,400);
        }
        if (elapsed == 250) {
            departed = mc.level.getChunkSource().getChunkNow(0,0) == null;
            teleport(mc,.5);
        }
        if (elapsed == 380) {
            restored = sampled() != second && (int)field(second,"query") == 0;
            if (!departed || !restored) throw new AssertionError("Visibility state survived chunk unload");
        }
    }

    private static void teleport(Minecraft mc,double x) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> server.getPlayerList().getPlayers().get(0).connection.teleport(x,-59.12,.5,0,0));
    }

    static void finish(Map<String,Object> out) {
        if (!reloaded || !departed || !restored) throw new AssertionError("Use at least 400 warmup ticks");
        out.put("mirrorReload",Map.of("resources",reloaded,"unload",departed,"restored",restored));
        first = second = null;
    }
}
