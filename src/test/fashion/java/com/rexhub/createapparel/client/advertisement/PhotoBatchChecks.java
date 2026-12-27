package com.rexhub.createapparel.client.advertisement;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.advertisement.AdvertisementScenes;
import com.rexhub.createapparel.photo.AdvertisingPhotoData;
import com.rexhub.createapparel.photo.PhotoLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;
import java.util.Locale;
import java.util.Map;

final class PhotoBatchChecks {
    private record Scene(String name, int count) {}
    private static final Scene[] CASES = {
            new Scene("fixed", 32), new Scene("fixed", 33), new Scene("fixed", 40), new Scene("fixed", 64),
            new Scene("rotate", 32), new Scene("rotate", 33), new Scene("rotate", 40), new Scene("rotate", 64),
            new Scene("mixed", 40), new Scene("mixed", 64), new Scene("fixed", 80), new Scene("overflow", 112), new Scene("pressure", 96),
            new Scene("pan", 64), new Scene("wide", 96)
    };
    private static final int FRAMES = 320;
    private static final Field SERIAL = field("serial");
    private static final Field IMAGES = field("IMAGES");
    private static final Field RESIDENT = field("residentBytes");
    private static final long LIMIT = 96L << 20;
    private static final Path CSV = Path.of(System.getProperty("apparel.fashionTest.projectDir"), "build",
            "photo-" + System.getProperty("apparel.photoBatch") + ".csv");
    private static final AdvertisingPhotoData[] PHOTOS = new AdvertisingPhotoData[160];
    private static final BitSet SEEN = new BitSet();
    private static int frame = -600, index, hits, minimum, maxBytes, fadeMisses;
    private static long start, lastSerial, generated, steady, steadyStart;

    private PhotoBatchChecks() {}

    private static Field field(String name) {
        try {
            var field = PhotoRenderCache.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    static boolean frame() throws Exception {
        var mc = Minecraft.getInstance();
        if (frame < 0) {
            frame++;
            if (frame == 0) {
                for (int i = 0; i < PHOTOS.length; i++) {
                    var photo = AdvertisementScenes.DEFAULTS.get(i % 3).displayPhoto();
                    var l = photo.layout();
                    PHOTOS[i] = photo.withLayout(new PhotoLayout(l.background(), l.framing(), l.aspect(),
                            l.horizontal(), l.vertical(), l.mirror(), i));
                }
                Files.writeString(CSV, "scene,count,frames,generated,steadyGenerated,uniqueShown,minShownLast80,hits,peakBytes,fps,steadyFps,fadeMisses\n");
                PhotoRenderCache.clear();
            }
            return false;
        }
        var scene = CASES[index];
        long now = System.nanoTime();
        long serial = SERIAL.getLong(null);
        if (frame == 0) {
            start = now;
            lastSerial = generated = serial;
            minimum = scene.count;
            maxBytes = hits = fadeMisses = 0;
            SEEN.clear();
        }
        if (frame == FRAMES - 80) {
            steady = serial;
            steadyStart = now;
        }
        if (serial - lastSerial > 1) throw new AssertionError("More than one new image");
        lastSerial = serial;
        maxBytes = Math.max(maxBytes, bytes());
        if (frame == FRAMES) {
            String line = String.format(Locale.ROOT, "%s,%d,%d,%d,%d,%d,%d,%d,%d,%.2f,%.2f,%d%n",
                    scene.name, scene.count, FRAMES, serial - generated, serial - steady, SEEN.cardinality(),
                    minimum, hits, maxBytes, FRAMES * 1e9 / (now - start), 80e9 / (now - steadyStart), fadeMisses);
            Files.writeString(CSV, line, StandardOpenOption.APPEND);
            LogUtils.getLogger().info("PHOTO_BATCH {}", line.strip());
            int expected = Math.min(scene.count, 96);
            if (serial != steady || minimum != expected || maxBytes > LIMIT || fadeMisses != 0)
                throw new AssertionError("Unstable cache " + line);
            int required = switch (scene.name) {
                case "mixed" -> scene.count * 3 / 2;
                case "pan" -> scene.count * 2;
                default -> expected;
            };
            if (serial - generated != required || SEEN.cardinality() != required)
                throw new AssertionError("Duplicate generation or missing photo " + line);
            frame = 0;
            if (++index == CASES.length) {
                rememberSession();
                return true;
            }
            PhotoRenderCache.clear();
            return false;
        }
        var graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        int shown = 0;
        boolean pan = scene.name.equals("pan") && frame >= 128;
        if (pan && frame == 128) mc.player.setYRot(mc.player.getYRot() + 90);
        for (int slot = 0; slot < scene.count; slot++) {
            int i = scene.name.equals("rotate") ? (slot + frame * 7) % scene.count : slot;
            boolean sign = scene.name.equals("mixed") && i % 2 == 0;
            int id = i + (pan || sign && frame >= 200 ? 64 : 0);
            var image = PhotoRenderCache.image(PHOTOS[id], scene.name.equals("wide") ? 2 : 1, 1);
            float fade = AdvertisementScenes.fade(frame, 0.5f);
            var next = sign ? PhotoRenderCache.nextImage(PHOTOS[id == i ? i + 64 : i], 1, 1, fade) : null;
            if (image == null) {
                if (sign && fade > 0) fadeMisses++;
                continue;
            }
            shown++;
            SEEN.set(id);
            draw(graphics, image, i);
            if (scene.name.equals("pressure") && i < 48) PhotoRenderCache.nextImage(PHOTOS[i + 96], 1, 1, 0);
            if (sign) {
                if (fade > 0) {
                    if (next == null) fadeMisses++;
                    else {
                        RenderSystem.enableBlend();
                        RenderSystem.setShaderColor(1, 1, 1, fade);
                        draw(graphics, next, i);
                        RenderSystem.setShaderColor(1, 1, 1, 1);
                        RenderSystem.disableBlend();
                    }
                }
            }
        }
        graphics.flush();
        int error = GL11.glGetError();
        if (error != GL11.GL_NO_ERROR) throw new AssertionError("Photo GL error " + error);
        int sinceChange = pan ? frame - 128 : frame;
        if (sinceChange > scene.count && shown != Math.min(scene.count, 96))
            throw new AssertionError("Flicker " + scene + " at " + frame + " shown=" + shown);
        hits += shown;
        if (frame >= FRAMES - 80) minimum = Math.min(minimum, shown);
        frame++;
        return false;
    }

    private static final Field PENDING = field("PENDING");
    private static java.util.List<net.minecraft.resources.ResourceLocation> oldTextures;

    private static void rememberSession() throws Exception {
        oldTextures = ((Map<?, ?>) IMAGES.get(null)).values().stream()
                .map(image -> ((PhotoRenderCache.Image) image).texture()).toList();
        if (oldTextures.isEmpty()) throw new AssertionError("No textures before disconnect");
    }

    static boolean rejoined() throws Exception {
        var mc = Minecraft.getInstance();
        if (frame == 0) {
            for (var id : oldTextures) {
                if (mc.getTextureManager().getTexture(id, null) != null) throw new AssertionError("Old texture " + id);
            }
            if (bytes() != 0 || !((Map<?, ?>) PENDING.get(null)).isEmpty()) throw new AssertionError("Old requests");
            generated = SERIAL.getLong(null);
            PhotoRenderCache.nextImage(PHOTOS[1], 1, 1, 0);
            PhotoRenderCache.image(PHOTOS[2], 1, 1);
            PhotoRenderCache.image(PHOTOS[2].copyIdentity(), 1, 1);
            PhotoRenderCache.image(PHOTOS[3], 1, 1);
            if (((Map<?, ?>) PENDING.get(null)).size() != 3) throw new AssertionError("Duplicate waiting key");
        } else if (frame == 1) {
            if (SERIAL.getLong(null) != generated + 1 || PhotoRenderCache.image(PHOTOS[2], 1, 1) == null)
                throw new AssertionError("Visible request lost to prefetch");
            PhotoRenderCache.nextImage(PHOTOS[1], 1, 1, 0);
        } else {
            if (SERIAL.getLong(null) != generated + 2 || !((Map<?, ?>) PENDING.get(null)).isEmpty()
                    || PhotoRenderCache.image(PHOTOS[1], 1, 1) == null || bytes() != (2 << 20))
                throw new AssertionError("Offscreen request or missing prefetch");
            if (GL11.glGetError() != GL11.GL_NO_ERROR) throw new AssertionError("GL error after reconnect");
            LogUtils.getLogger().info("PHOTO_REJOIN_OK retired={} deduplicated canceled preloaded", oldTextures.size());
            return true;
        }
        frame++;
        return false;
    }

    private static void draw(GuiGraphics graphics, PhotoRenderCache.Image image, int i) {
        graphics.blit(image.texture(), i % 12 * 40, i / 12 * 40, 0, 0, 40, 40, 40, 40);
    }

    private static int bytes() throws Exception {
        int bytes = 0;
        for (var value : ((Map<?, ?>) IMAGES.get(null)).values()) {
            var image = (PhotoRenderCache.Image) value;
            bytes += image.width() * image.height() * 4;
        }
        if (bytes != RESIDENT.getLong(null)) throw new AssertionError("Incorrect byte accounting");
        return bytes;
    }
}
