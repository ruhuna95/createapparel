package com.rexhub.createapparel.production;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.nio.file.Files;

@net.neoforged.fml.common.EventBusSubscriber(modid = ProductionProbe.ID, value = Dist.CLIENT)
public final class ProductionClientProbe {
    private static boolean sent, done;
    private static int frames;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen screen) screen.onClose();
            if (Boolean.getBoolean("apparel.production.titleSmoke")) {
                if (mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen && mc.getOverlay() == null && ++frames >= 40) {
                    try (var screenshot = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                        screenshot.writeToFile(ProductionProbe.ROOT.resolve("title.png"));
                    }
                    ProductionProbe.mark("client-title-passed");
                    LogUtils.getLogger().info("PRODUCTION_CLIENT_TITLE_PASSED");
                    done = true;
                    mc.stop();
                }
                return;
            }
            if (mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            mc.options.pauseOnLostFocus = false;
            mc.options.framerateLimit().set(30);
            if (!Files.exists(ProductionProbe.ROOT.resolve("server-armed"))) return;
            if (!sent) {
                ProductionProbe.require(com.rexhub.createapparel.client.mixin.RenderSystemAccessor.createapparel$vertexSorting() != null, "RenderSystem accessor not applied");
                ProductionProbe.require(mc.levelRenderer instanceof com.rexhub.createapparel.client.mirror.MirrorLevelRendererAccess, "LevelRenderer Mixin not applied");
                mc.getConnection().send(new ServerboundSetCarriedItemPacket(1));
                mc.getConnection().send(new ServerboundSetCarriedItemPacket(0));
                ProductionProbe.mark("client-packet-sent");
                sent = true;
            }
            if (!Files.exists(ProductionProbe.ROOT.resolve("server-passed")) || ++frames < 40) return;
            try (var screenshot = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                screenshot.writeToFile(ProductionProbe.ROOT.resolve("connected.png"));
            }
            ProductionProbe.mark("client-passed");
            LogUtils.getLogger().info("PRODUCTION_CLIENT_PROBE_PASSED");
            done = true;
            mc.stop();
        } catch (Throwable failure) {
            done = true;
            LogUtils.getLogger().error("PRODUCTION_PROBE_FAILED", failure);
            try { ProductionProbe.mark("failed"); } catch (Exception e) { failure.addSuppressed(e); }
            mc.stop();
        }
    }
}
