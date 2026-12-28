package com.rexhub.createapparel.client.advertisement;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import com.rexhub.createapparel.apparel.ArmProfile;
import com.rexhub.createapparel.client.CreateApparelClient;
import com.rexhub.createapparel.client.citizen.ClientCitizenAssets;
import com.rexhub.createapparel.client.compat.IrisCompat;
import com.rexhub.createapparel.client.garment.*;
import com.rexhub.createapparel.client.mixin.RenderSystemAccessor;
import com.rexhub.createapparel.client.model.CitizenModel;
import com.rexhub.createapparel.client.renderer.CommonGarmentRenderer;
import com.rexhub.createapparel.entity.CitizenAge;
import com.rexhub.createapparel.entity.CitizenAppearance;
import com.rexhub.createapparel.entity.PosePreset;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.photo.AdvertisingPhotoData;
import com.rexhub.createapparel.photo.PhotoLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import java.util.*;

public final class PhotoRenderCache {
    public record Image(ResourceLocation texture, int width, int height) {
        long bytes() { return (long) width * height * 4; }
    }

    private record Key(UUID player, CitizenAppearance appearance, CitizenAge age, List<AdvertisingPhotoData.Garment> garments,
                       PosePreset pose, PhotoLayout layout, int width, int height, ResourceLocation skin, ArmProfile arms,
                       long generation) {
        long bytes() { return (long) width * height * 4; }
    }

    private static final long MAX_BYTES = 96L << 20;
    private static final int MAX_PENDING = 512;
    private static final List<Image> RETIRED = new ArrayList<>();
    private static final LinkedHashMap<Key, Image> IMAGES = new LinkedHashMap<>(16, 0.75F, true);
    private static final LinkedHashMap<Key, Request> PENDING = new LinkedHashMap<>();
    private static final Set<Image> VISIBLE = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<Image> PREFETCHED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<UUID, Skin> SKINS = new LinkedHashMap<>(16, 0.75F, true);
    private static final ByteBufferBuilder PHOTO_BUFFER = new ByteBufferBuilder(262144);

    private static final class Request {
        final AdvertisingPhotoData photo;
        long requested, visible = -1;

        Request(AdvertisingPhotoData photo) { this.photo = photo; }
    }

    static final class Skin {
        private PlayerSkin current;
        private long nextRefresh;
        private long revision;

        Skin(UUID id) {
            current = DefaultPlayerSkin.get(id);
        }

        ArmProfile arms() {
            return current.model() == PlayerSkin.Model.SLIM ? ArmProfile.SLIM : ArmProfile.CLASSIC;
        }

        ResourceLocation texture() {
            return current.texture();
        }

        boolean accept(PlayerSkin loaded) {
            if (loaded == null || loaded.textureUrl() == null) return false;
            current = loaded;
            return true;
        }

        void refresh(UUID id, Minecraft minecraft) {
            var connection = minecraft.getConnection();
            var info = connection == null ? null : connection.getPlayerInfo(id);
            long now = net.minecraft.Util.getMillis();
            if (info != null && accept(info.getSkin())) {
                nextRefresh = now + 60000;
                revision++;
                return;
            }
            if (now < nextRefresh || connection == null || id.version() == 3) return;
            nextRefresh = now + 60000;
            long request = ++revision;
            SkullBlockEntity.fetchGameProfile(id)
                    .thenComposeAsync(profile -> profile.filter(p -> id.equals(p.getId()))
                            .map(minecraft.getSkinManager()::getOrLoad)
                            .orElseGet(() -> java.util.concurrent.CompletableFuture.completedFuture(null)), minecraft)
                    .whenCompleteAsync((loaded, failure) -> {
                        if (failure == null && revision == request && connection == minecraft.getConnection()
                                && SKINS.get(id) == this && loaded != null && loaded.secure()) accept(loaded);
                    }, minecraft);
        }
    }

    private static long serial, lastGeneration = -1, frame, residentBytes;
    private static boolean generated;

    private PhotoRenderCache() { }

    public static void clear() {
        SKINS.clear();
        clearImages();
    }

    private static void clearImages() {
        RETIRED.addAll(IMAGES.values());
        IMAGES.clear();
        PENDING.clear();
        VISIBLE.clear();
        PREFETCHED.clear();
    }

    private static long checkGeneration() {
        long generation = ClientGarmentAssets.INSTANCE.generation();
        if (lastGeneration != generation) {
            clearImages();
            lastGeneration = generation;
        }
        return generation;
    }

    static void endFrame() {
        if (!PENDING.isEmpty()) ClientAdvertisementChannels.checkConnection();
        checkGeneration();
        for (var image : RETIRED) release(image);
        RETIRED.clear();
        if (!PENDING.isEmpty()) finishRequests();
        VISIBLE.clear();
        PREFETCHED.clear();
        generated = false;
        frame++;
    }

    private static void release(Image image) {
        Minecraft.getInstance().getTextureManager().release(image.texture());
        residentBytes -= image.bytes();
    }

    private static void finishRequests() {
        // Only now are all main, mirror and GUI requests known. Keep FIFO order across frames.
        Key current = null, next = null;
        long visibleBytes = 0, nextBytes = 0;
        if (!generated) {
            for (var image : VISIBLE) visibleBytes += image.bytes();
            for (var image : PREFETCHED) nextBytes += image.bytes();
        }
        var iterator = PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var request = entry.getValue();
            var key = entry.getKey();
            if (request.requested != frame) iterator.remove();
            else if (!generated && current == null) {
                if (request.visible == frame) {
                    if (key.bytes() <= MAX_BYTES - visibleBytes) current = key;
                } else if (next == null && key.bytes() <= MAX_BYTES - visibleBytes - nextBytes) {
                    next = key;
                }
            }
        }
        var selected = current != null ? current : next;
        if (selected == null) return;
        long limit = MAX_BYTES - selected.bytes();
        if (residentBytes > limit) evict(limit, false);
        if (residentBytes > limit && current != null) evict(limit, true);
        if (residentBytes <= limit) generate(selected, PENDING.remove(selected).photo);
    }

    private static void evict(long limit, boolean includePrefetch) {
        var iterator = IMAGES.values().iterator();
        while (residentBytes > limit && iterator.hasNext()) {
            var image = iterator.next();
            if (VISIBLE.contains(image) || !includePrefetch && PREFETCHED.contains(image)) continue;
            iterator.remove();
            release(image);
        }
    }

    @javax.annotation.Nullable
    public static Image image(AdvertisingPhotoData photo, int screenWidth, int screenHeight) {
        return request(photo, screenWidth, screenHeight, true);
    }

    @javax.annotation.Nullable
    static Image nextImage(AdvertisingPhotoData photo, int width, int height, float fade) {
        return request(photo, width, height, fade > 0);
    }

    @javax.annotation.Nullable
    private static Image request(AdvertisingPhotoData photo, int screenWidth, int screenHeight, boolean visible) {
        ClientAdvertisementChannels.checkConnection();
        long generation = checkGeneration();
        int largest = Math.max(screenWidth, screenHeight);
        int unit = Math.max(1, 512 / Math.max(1, largest));
        int width = Math.max(1, screenWidth * unit), height = Math.max(1, screenHeight * unit);
        var skin = photo.playerId() == null ? null : skin(photo.playerId());
        var key = new Key(photo.playerId(), photo.appearance(), photo.age(), photo.garments(), photo.pose(), photo.layout(),
                width, height, skin == null ? DefaultPlayerSkin.getDefaultTexture() : skin.texture(),
                skin == null ? photo.appearance().armProfile() : skin.arms(), generation);
        var image = IMAGES.get(key);
        if (image == null && visible && !generated && PENDING.isEmpty() && key.bytes() <= MAX_BYTES - residentBytes
                && !IrisCompat.shadersActive())
            image = generate(key, photo);
        if (image != null) {
            if (visible) {
                VISIBLE.add(image);
                PREFETCHED.remove(image);
            } else if (!VISIBLE.contains(image)) PREFETCHED.add(image);
            return image;
        }

        var request = PENDING.get(key);
        if (request == null) {
            if (PENDING.size() >= (visible ? MAX_PENDING : MAX_PENDING / 2)) return null;
            request = new Request(photo);
            PENDING.put(key, request);
        }
        request.requested = frame;
        if (visible) request.visible = frame;
        return null;
    }

    private static Image generate(Key key, AdvertisingPhotoData photo) {
        generated = true;
        var image = render(photo, key);
        IMAGES.put(key, image);
        residentBytes += image.bytes();
        return image;
    }

    private static Skin skin(UUID id) {
        if (SKINS.size() >= 128 && !SKINS.containsKey(id)) SKINS.remove(SKINS.keySet().iterator().next());
        var skin = SKINS.computeIfAbsent(id, Skin::new);
        skin.refresh(id, Minecraft.getInstance());
        return skin;
    }
    private static Image render(AdvertisingPhotoData photo, Key key) {
        int width = key.width(), height = key.height();
        ResourceLocation skin = key.player() == null ? null : key.skin();
        var minecraft = Minecraft.getInstance();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4]; GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix()); var sorting = RenderSystemAccessor.createapparel$vertexSorting();
        var modelView = RenderSystem.getModelViewStack(); modelView.pushMatrix();
        var previousShader = RenderSystem.getShader(); var previousColor = RenderSystem.getShaderColor().clone();
        int previousTexture = RenderSystem.getShaderTexture(0);
        int boundTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        var lights = RenderSystemAccessor.createapparel$shaderLightDirections();
        var previousLight0 = lights[0];
        var previousLight1 = lights[1];
        float[] clear = new float[4]; GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend = GL11.glIsEnabled(GL11.GL_BLEND), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        PhotoTarget target = null;
        try {
            target = new PhotoTarget(width, height);
            RenderSystem.setShaderFogStart(1000000); RenderSystem.setShaderFogEnd(10000000);
            com.mojang.blaze3d.platform.GlStateManager._disableScissorTest(); RenderSystem.depthMask(true); RenderSystem.setShaderColor(1, 1, 1, 1);
            int rgb = photo.layout().background().tintRgb(); target.setClearColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1);
            target.clear(Minecraft.ON_OSX); target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, width, height, 0, -1000, 1000), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.identity(); RenderSystem.applyModelViewMatrix(); RenderSystem.enableDepthTest(); RenderSystem.disableCull();
            RenderSystem.setShaderLights(new org.joml.Vector3f(0.2F, -0.5F, 1).normalize(),
                    new org.joml.Vector3f(-0.2F, 0.4F, 1).normalize());
            ArmProfile arms = key.arms();
            HumanoidModel<?> model = skin == null ? new CitizenModel(minecraft.getEntityModels().bakeLayer(CreateApparelClient.CITIZEN_LAYER))
                    : new PlayerModel<>(minecraft.getEntityModels().bakeLayer(arms == ArmProfile.SLIM ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), arms == ArmProfile.SLIM);
            pose(model, photo.pose());
            model.leftArm.y = model.rightArm.y = arms == ArmProfile.SLIM ? 2.5F : 2;
            if (model instanceof CitizenModel citizen) citizen.applyAge(photo.age());
            var loadout = photo.loadout(ClientGarmentAssets::getDefinition);
            var snapshot = new LoadoutRenderSnapshot(loadout, arms, photo.appearance().chestProfile());
            var bounds = new Bounds(); PoseStack measure = new PoseStack(); measure.mulPose(Axis.YP.rotationDegrees(180 + photo.layout().bodyYaw()));
            subject(photo, model, snapshot, measure, type -> bounds, skin);
            double minY = bounds.minY, maxY = bounds.maxY;
            if (photo.layout().framing() == com.rexhub.createapparel.photo.PhotoLayout.Framing.UPPER_BODY) maxY = Math.min(maxY, 0.8);
            if (photo.layout().framing() == com.rexhub.createapparel.photo.PhotoLayout.Framing.CLOSE_UP) maxY = Math.min(maxY, 0.12);
            var placement = PhotoLayoutMath.place(width, height, bounds.minX, minY, bounds.maxX, maxY, photo.layout());
            PoseStack pose = new PoseStack(); pose.translate(placement.x(), placement.y(), 0);
            pose.scale((float) placement.scale(), (float) placement.scale(), (float) placement.scale());
            if (photo.layout().mirror()) { pose.translate(bounds.minX + bounds.maxX, 0, 0); pose.scale(-1, 1, 1); }
            pose.mulPose(Axis.YP.rotationDegrees(180 + photo.layout().bodyYaw()));
            var buffers = MultiBufferSource.immediate(PHOTO_BUFFER); subject(photo, model, snapshot, pose, buffers, skin); buffers.endBatch();
            var location = ResourceLocation.fromNamespaceAndPath("createapparel", "advertising_photo/" + serial++);
            minecraft.getTextureManager().register(location, new TargetTexture(target.getColorTextureId()));
            target.detachColor();
            return new Image(location, width, height);
        } finally {
            if (target != null) target.destroyBuffers();
            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            RenderSystem.setProjectionMatrix(projection, sorting); modelView.popMatrix(); RenderSystem.applyModelViewMatrix();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.depthMask(depthMask); RenderSystem.setShaderLights(previousLight0, previousLight1);
            RenderSystem.setShaderFogStart(fogStart); RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShader(() -> previousShader); RenderSystem.setShaderColor(previousColor[0], previousColor[1], previousColor[2], previousColor[3]);
            RenderSystem.setShaderTexture(0, previousTexture); com.mojang.blaze3d.platform.GlStateManager._bindTexture(boundTexture);
            com.mojang.blaze3d.platform.GlStateManager._clearColor(clear[0], clear[1], clear[2], clear[3]);
            if (scissor) com.mojang.blaze3d.platform.GlStateManager._enableScissorTest();
        }
    }
    private static void pose(HumanoidModel<?> model, PosePreset preset) {
        var rotations = preset.rotations();
        rotate(model.head, rotations.head()); rotate(model.body, rotations.body()); rotate(model.leftArm, rotations.leftArm());
        rotate(model.rightArm, rotations.rightArm()); rotate(model.leftLeg, rotations.leftLeg()); rotate(model.rightLeg, rotations.rightLeg()); model.hat.copyFrom(model.head);
    }
    private static void rotate(net.minecraft.client.model.geom.ModelPart part, PosePreset.Rotation rotation) {
        part.setRotation(rotation.x() * net.minecraft.util.Mth.DEG_TO_RAD, rotation.y() * net.minecraft.util.Mth.DEG_TO_RAD, rotation.z() * net.minecraft.util.Mth.DEG_TO_RAD);
    }
    private static void subject(AdvertisingPhotoData photo, HumanoidModel<?> model, LoadoutRenderSnapshot snapshot, PoseStack pose,
                                MultiBufferSource buffers, @javax.annotation.Nullable ResourceLocation skin) {
        int light = LightTexture.FULL_BRIGHT, overlay = OverlayTexture.NO_OVERLAY; var appearance = photo.appearance();
        ClientGarmentAssets.INSTANCE.resolveBody(snapshot.armProfile(), appearance.chestProfile()).ifPresent(parts ->
                CommonGarmentRenderer.renderHumanoidSupport(parts, model, snapshot.armProfile(), appearance.skinTone().tintRgb(), pose, buffers, light, overlay));
        ClientGarmentAssets.INSTANCE.resolveDefaultUnderwear(appearance.chestProfile(), snapshot.garment(GarmentSlot.INNER_TOP).isEmpty()
                && snapshot.garment(GarmentSlot.TOP).isEmpty(), snapshot.garment(GarmentSlot.INNER_BOTTOM).isEmpty()).ifPresent(parts ->
                CommonGarmentRenderer.renderHumanoidSupport(parts, model, snapshot.armProfile(), 0xFFFFFF, pose, buffers, light, overlay));
        if (skin != null) {
            var vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(skin)); model.head.render(pose, vertices, light, overlay); model.hat.render(pose, vertices, light, overlay);
        } else {
            var style = ClientCitizenAssets.INSTANCE.resolve(appearance.hairStyleId());
            var vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(CitizenTextureCache.get(appearance, style)));
            model.head.render(pose, vertices, light, overlay);
            boolean covered = snapshot.garment(GarmentSlot.HEAD).isPresent();
            if (style.hatPolicy().showHat(covered)) model.hat.render(pose, vertices, light, overlay);
            if (style.hatPolicy().showExtra(covered)) style.geometry().ifPresent(extra -> extra.renderHeadAttached(pose, vertices, light, overlay, model.head, style.hatPolicy().showHat(covered)));
        }
        CommonGarmentRenderer.renderHumanoid(new GarmentRenderContext(model, snapshot), pose, buffers, light, overlay);
    }

    private static final class PhotoTarget extends TextureTarget {
        PhotoTarget(int width, int height) { super(width, height, true, Minecraft.ON_OSX); }

        // TextureManager owns the color attachment after registration. Only the FBO and depth are temporary.
        void detachColor() { colorTextureId = -1; }
    }

    private static final class TargetTexture extends AbstractTexture {
        TargetTexture(int color) { id = color; }
        @Override public void load(ResourceManager resources) { }
    }

    private static final class Bounds implements VertexConsumer {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        @Override public VertexConsumer addVertex(float x, float y, float z) { minX = Math.min(minX, x); minY = Math.min(minY, y); maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
