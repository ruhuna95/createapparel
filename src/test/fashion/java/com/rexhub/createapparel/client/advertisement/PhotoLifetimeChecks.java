package com.rexhub.createapparel.client.advertisement;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.photo.AdvertisingPhotoData;
import com.rexhub.createapparel.photo.PhotoLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.Map;

final class PhotoLifetimeChecks {
    private static final ByteBufferBuilder BUFFER = new ByteBufferBuilder(1024);
    private static List<ResourceLocation> beforeReload;
    private static ResourceLocation pending;
    private static int step;
    private static int angle;
    private static final long LIMIT = 96L << 20;

    private static AdvertisingPhotoData rotated(AdvertisingPhotoData photo, int yaw) {
        var layout = photo.layout();
        return photo.withLayout(new PhotoLayout(layout.background(), layout.framing(), layout.aspect(),
                layout.horizontal(), layout.vertical(), layout.mirror(), yaw));
    }

    private PhotoLifetimeChecks() {}

    private static Map<?, PhotoRenderCache.Image> images() throws ReflectiveOperationException {
        var field = PhotoRenderCache.class.getDeclaredField("IMAGES");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var images = (Map<?, PhotoRenderCache.Image>) field.get(null);
        return images;
    }

    static void remember() throws ReflectiveOperationException {
        beforeReload = images().values().stream().map(PhotoRenderCache.Image::texture).toList();
        if (beforeReload.isEmpty()) throw new AssertionError("No photos before reload");
    }

    static boolean done() { return step == 5; }

    static void frame(AdvertisingPhotoData photo) throws ReflectiveOperationException {
        var textures = Minecraft.getInstance().getTextureManager();
        if (pending != null) {
            if (textures.getTexture(pending, null) != null) throw new AssertionError("Texture retained " + pending);
            pending = null;
        }
        if (step == 0) {
            for (var id : beforeReload)
                if (textures.getTexture(id, null) != null) throw new AssertionError("Stale after reload " + id);
            step++;
        }
        if (step == 1) {
            long bytes = images().values().stream().mapToLong(PhotoRenderCache.Image::bytes).sum();
            if (bytes > LIMIT) throw new AssertionError("Photo cache overflow");
            if (bytes <= LIMIT - (1 << 20)) {
                PhotoRenderCache.image(rotated(photo, angle++), 1, 1);
                return;
            }
            var eldest = images().values().iterator().next();
            submit(eldest, () -> {
                if (PhotoRenderCache.image(rotated(photo, 359), 1, 1) != null) throw new AssertionError("Exceeded live target limit");
            });
        } else if (step == 2 || step == 3) {
            var image = PhotoRenderCache.image(rotated(photo, 359), 1, 1);
            if (image == null) return;
            if (step == 2 && images().values().stream().mapToLong(PhotoRenderCache.Image::bytes).sum() > LIMIT) throw new AssertionError("LRU refill");
            submit(image, () -> {
                if (step == 2) {
                    var connection = ClientAdvertisementChannels.class.getDeclaredField("connection");
                    connection.setAccessible(true);
                    connection.set(null, new Object());
                    ClientAdvertisementChannels.checkConnection();
                } else {
                    var generation = PhotoRenderCache.class.getDeclaredField("lastGeneration");
                    generation.setAccessible(true);
                    generation.setLong(null, -1);
                }
                var replacement = PhotoRenderCache.image(rotated(photo, 359), 1, 1);
                if (replacement == image || images().containsValue(image))
                    throw new AssertionError("Stale key");
            });
        } else {
            LogUtils.getLogger().info("PHOTO_LIFETIME_OK reload={} capacityMiB=96 connection generation", beforeReload.size());
            step++;
            return;
        }
        step++;
    }

    private interface Invalidation {
        void run() throws ReflectiveOperationException;
    }

    private static void submit(PhotoRenderCache.Image image, Invalidation invalidation) throws ReflectiveOperationException {
        pending = image.texture();
        var textures = Minecraft.getInstance().getTextureManager();
        var original = textures.getTexture(pending, null);
        int id = original.getId();
        var buffers = MultiBufferSource.immediate(BUFFER);
        var vertices = buffers.getBuffer(step == 2 ? RenderType.entityTranslucent(pending) : RenderType.entityCutoutNoCull(pending));
        for (int i = 0; i < 4; i++) {
            int u = i == 1 || i == 2 ? 1 : 0;
            int v = i >= 2 ? 1 : 0;
            vertices.addVertex(u, v, 0).setColor(255, 255, 255, 255).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        }
        invalidation.run();
        if (textures.getTexture(pending, null) != original || !GL11.glIsTexture(id)) throw new AssertionError("Early release");
        buffers.endBatch();
        if (textures.getTexture(pending, null) != original || original.getId() != id) throw new AssertionError("Changed during draw");
    }
}
