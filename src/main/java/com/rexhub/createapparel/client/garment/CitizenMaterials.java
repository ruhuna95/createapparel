package com.rexhub.createapparel.client.garment;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.GarmentPartModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

import java.io.IOException;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class CitizenMaterials implements VertexConsumer, MultiBufferSource {
    private static final int SIZE = 1024;
    private static final int STEP = 66;
    private static final int SIDE = SIZE / STEP;
    private static final int UPLOAD_LIMIT = 8;
    private static final int HEAD_LIMIT = 128;
    private static final int SUPPORT_LIMIT = 6;
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(CreateApparel.MOD_ID, "dynamic/citizen_cloth");
    private static final Map<ResourceLocation, Tile> LIVE = new HashMap<>();
    private static final Map<ResourceLocation, DynamicTexture> QUEUE = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Dimensions> SUPPORT = new LinkedHashMap<>();
    private static final Set<ResourceLocation> CHECKED = new HashSet<>();
    private static final Set<ResourceLocation> HEADS = new HashSet<>();
    private static final Map<GarmentPartModel, Boolean> ELIGIBLE = new IdentityHashMap<>();
    private static final BitSet USED = new BitSet();
    private static final boolean SUPPORTED = !ModList.get().isLoaded("oculus") && !ModList.get().isLoaded("iris");
    private static final BitSet VISIBLE_HEADS = new BitSet();
    private static boolean headPressure;
    private static DynamicTexture page;

    private record Dimensions(int width, int height) {}
    private record Tile(int index, float u, float v, float width, float height) {}

    private final MultiBufferSource parent;
    private RenderType last;
    private VertexConsumer stream;
    private Tile tile;
    private ResourceLocation texture;

    private CitizenMaterials(MultiBufferSource parent) {
        this.parent = parent;
    }

    public static MultiBufferSource wrap(MultiBufferSource source) {
        return SUPPORTED && source.getClass() == MultiBufferSource.BufferSource.class ? new CitizenMaterials(source) : source;
    }

    static void release(ResourceLocation id) {
        QUEUE.remove(id);
        HEADS.remove(id);
        var tile = LIVE.remove(id);
        if (tile != null) USED.clear(tile.index);
    }

    static void clear() {
        if (page != null) Minecraft.getInstance().getTextureManager().release(ID);
        page = null;
        LIVE.clear();
        HEADS.clear();
        VISIBLE_HEADS.clear();
        headPressure = false;
        CHECKED.clear();
        SUPPORT.clear();
        QUEUE.clear();
        ELIGIBLE.clear();
        USED.clear();
    }

    private static boolean fits(GarmentPartModel model) {
        if (model.translucent() || model.textureWidth() > STEP - 2 || model.textureHeight() > STEP - 2) return false;
        for (var element : model.elements()) {
            for (var face : element.bakedFaces()) {
                for (var vertex : face.vertices()) {
                    if (!(vertex.u() >= 0 && vertex.u() <= model.textureWidth()
                            && vertex.v() >= 0 && vertex.v() <= model.textureHeight())) return false;
                }
            }
        }
        return true;
    }

    public void prepare(GarmentPartModel model, ResourceLocation id) {
        texture = id;
        tile = null;
        if (!ELIGIBLE.computeIfAbsent(model, CitizenMaterials::fits)) return;
        tile = LIVE.get(id);
        if (tile != null || !room() || QUEUE.containsKey(id)) return;
        if (Minecraft.getInstance().getTextureManager().getTexture(id) instanceof DynamicTexture source
                && source.getPixels() != null && source.getPixels().getWidth() == model.textureWidth()
                && source.getPixels().getHeight() == model.textureHeight()) QUEUE.put(id, source);
    }

    public void prepareSupport(GarmentPartModel model, ResourceLocation id) {
        texture = id;
        tile = null;
        if (!ELIGIBLE.computeIfAbsent(model, CitizenMaterials::fits)) return;
        prepareStatic(id, model.textureWidth(), model.textureHeight());
    }

    public void prepareMannequin(ResourceLocation id) {
        texture = id;
        prepareStatic(id, 64, 64);
    }

    private void prepareStatic(ResourceLocation id, int width, int height) {
        tile = LIVE.get(id);
        if (tile == null && CHECKED.size() < SUPPORT_LIMIT && room() && CHECKED.add(id)) {
            SUPPORT.put(id, new Dimensions(width, height));
        }
    }

    public static VertexConsumer head(MultiBufferSource buffers, ResourceLocation id) {
        if (buffers instanceof CitizenMaterials materials) {
            materials.texture = id;
            materials.tile = LIVE.get(id);
            if (materials.tile != null) VISIBLE_HEADS.set(materials.tile.index);
            else if (!HEADS.contains(id)) queueHead(id);
        }
        return buffers.getBuffer(RenderType.entityCutoutNoCull(id));
    }

    private static void queueHead(ResourceLocation id) {
        if (HEADS.size() >= HEAD_LIMIT || !room()) {
            headPressure = true;
            return;
        }
        if (Minecraft.getInstance().getTextureManager().getTexture(id) instanceof DynamicTexture source
                && source.getPixels() != null && source.getPixels().getWidth() == 64 && source.getPixels().getHeight() == 32) {
            HEADS.add(id);
            QUEUE.put(id, source);
        }
    }

    private static boolean room() {
        return QUEUE.size() + SUPPORT.size() + LIVE.size() < SIDE * SIDE;
    }

    private static void uploadSupport(ResourceLocation id, Dimensions dimensions) {
        var client = Minecraft.getInstance();
        if (client.getTextureManager().getTexture(id).getClass() != SimpleTexture.class) return;
        var resource = client.getResourceManager().getResource(id).orElse(null);
        if (resource == null || !resource.sourcePackId().equals("mod_resources")) return;
        try {
            if (resource.metadata().getSection(TextureMetadataSection.SERIALIZER).isPresent()) return;
            try (var input = resource.open(); var image = NativeImage.read(input)) {
                if (image.getWidth() == dimensions.width && image.getHeight() == dimensions.height) upload(id, image);
            }
        } catch (IOException ignored) {
            // Keep the original texture when its source cannot be decoded.
        }
    }

    static void endFrame() {
        if (headPressure) {
            var heads = HEADS.iterator();
            while (heads.hasNext()) {
                var id = heads.next();
                var cached = LIVE.get(id);
                if (cached != null && !VISIBLE_HEADS.get(cached.index)) {
                    heads.remove();
                    LIVE.remove(id);
                    USED.clear(cached.index);
                }
            }
            headPressure = false;
        }
        VISIBLE_HEADS.clear();
        if (QUEUE.isEmpty() && SUPPORT.isEmpty()) return;
        if (page == null) {
            page = new DynamicTexture(SIZE, SIZE, true);
            Minecraft.getInstance().getTextureManager().register(ID, page);
        }
        page.bind();
        int budget = UPLOAD_LIMIT - SUPPORT.size();
        SUPPORT.forEach(CitizenMaterials::uploadSupport);
        SUPPORT.clear();
        var entries = QUEUE.entrySet().iterator();
        for (int i = 0; i < budget && entries.hasNext(); i++) {
            var entry = entries.next();
            var src = entry.getValue().getPixels();
            var id = entry.getKey();
            entries.remove();
            if (src != null) upload(id, src);
            else HEADS.remove(id);
        }
    }

    private static void upload(ResourceLocation id, NativeImage src) {
        var output = page.getPixels();
        int index = USED.nextClearBit(0);
        int x = index % SIDE * STEP + 1, y = index / SIDE * STEP + 1;
        int w = src.getWidth(), h = src.getHeight();
        // Preserve GL_REPEAT at either side of a tile, including vertices exactly on the UV boundary.
        for (int v = -1; v <= h; v++) {
            for (int u = -1; u <= w; u++) {
                output.setPixelRGBA(x + u, y + v, src.getPixelRGBA((u + w) % w, (v + h) % h));
            }
        }
        output.upload(0, x - 1, y - 1, x - 1, y - 1, w + 2, h + 2, false, false, false, false);
        LIVE.put(id, new Tile(index, (float)x / SIZE, (float)y / SIZE, (float)w / SIZE, (float)h / SIZE));
        USED.set(index);
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (type != RenderType.entityCutoutNoCull(texture)) {
            last = null;
            return parent.getBuffer(type);
        }
        if (tile != null) type = RenderType.entityCutoutNoCull(ID);
        if (type != last) {
            stream = parent.getBuffer(type);
            last = type;
        }
        return tile == null ? stream : this;
    }

    boolean direct() {
        return stream.getClass() == BufferBuilder.class;
    }

    @Override
    public void vertex(float x, float y, float z, float red, float green, float blue, float alpha,
                       float u, float v, int overlay, int light, float nx, float ny, float nz) {
        stream.vertex(x, y, z, red, green, blue, alpha, tile.u + u * tile.width, tile.v + v * tile.height,
                overlay, light, nx, ny, nz);
    }

    @Override public VertexConsumer vertex(double x, double y, double z) { stream.vertex(x, y, z); return this; }
    @Override public VertexConsumer color(int r, int g, int b, int a) { stream.color(r, g, b, a); return this; }
    @Override public VertexConsumer uv(float u, float v) { stream.uv(tile.u + u * tile.width, tile.v + v * tile.height); return this; }
    @Override public VertexConsumer overlayCoords(int u, int v) { stream.overlayCoords(u, v); return this; }
    @Override public VertexConsumer uv2(int u, int v) { stream.uv2(u, v); return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { stream.normal(x, y, z); return this; }
    @Override public void endVertex() { stream.endVertex(); }
    @Override public void defaultColor(int r, int g, int b, int a) { stream.defaultColor(r, g, b, a); }
    @Override public void unsetDefaultColor() { stream.unsetDefaultColor(); }
}
