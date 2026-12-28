package com.rexhub.createapparel.client.advertisement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

@EventBusSubscriber(modid = "createapparel", value = Dist.CLIENT)
public final class ScreenClarityChecks {
    private static final Map<String, Integer> COUNTS = new HashMap<>();
    private static final String ROOT = System.getProperty("apparel.fashionTest.projectDir",
            System.getProperty("apparel.gaugeTest.projectDir"));
    private static Screen last;
    private static String name;
    private static int frame;
    private static int original;

    @SubscribeEvent
    public static void before(ScreenEvent.Render.Pre event) {
        var screen = event.getScreen();
        if (ROOT == null || !screen.getClass().getName().startsWith("com.rexhub.createapparel.")) return;
        if (last != screen) {
            last = screen;
            frame = 0;
            name = screen.getClass().getSimpleName();
            if (name.isEmpty()) name = screen.getClass().getSuperclass().getSimpleName();
            COUNTS.merge(name, 1, Integer::sum);
        }
        frame++;
        if (frame == 2 || frame == 4) {
            var blur = Minecraft.getInstance().options.menuBackgroundBlurriness();
            original = blur.get();
            blur.set(frame == 2 ? 0 : 10);
        }
    }

    @SubscribeEvent
    public static void after(ScreenEvent.Render.Post event) throws IOException {
        if (event.getScreen() != last || (frame != 2 && frame != 4)) return;
        var mc = Minecraft.getInstance();
        var blur = mc.options.menuBackgroundBlurriness();
        try {
            event.getGuiGraphics().flush();
            String file = "clarity-" + name + "-" + COUNTS.get(name) + "-" + blur.get() + ".png";
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(Path.of(ROOT, "build", System.getProperty("apparel.screenFolder", ""), file));
            }
        } finally {
            blur.set(original);
        }
    }

    @SubscribeEvent
    public static void close(ScreenEvent.Closing event) {
        if (last == event.getScreen()) last = null;
    }
}
