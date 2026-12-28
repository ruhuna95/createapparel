package com.rexhub.createapparel.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rexhub.createapparel.client.CreateApparelClient;
import com.rexhub.createapparel.client.citizen.CitizenHairStyle;
import com.rexhub.createapparel.client.citizen.ClientCitizenAssets;
import com.rexhub.createapparel.client.garment.ApparelRenderFrame;
import com.rexhub.createapparel.client.garment.CitizenMaterials;
import com.rexhub.createapparel.client.garment.CitizenTextureCache;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets;
import com.rexhub.createapparel.client.garment.FlexibleGeometryCache;
import com.rexhub.createapparel.client.garment.LoadoutRenderSnapshot;
import com.rexhub.createapparel.client.model.CitizenModel;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.entity.CitizenAppearance;
import com.rexhub.createapparel.garment.GarmentSlot;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

public final class CitizenRenderer extends EntityRenderer<Citizen> {
    private static int previewDepth;
    private final CitizenModel model;
    private final WeakHashMap<Citizen, CachedLoadout> snapshots = new WeakHashMap<>();
    private java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> snapshotLevel = new java.lang.ref.WeakReference<>(null);

    public CitizenRenderer(EntityRendererProvider.Context context) {
        super(context);
        model = new CitizenModel(context.bakeLayer(CreateApparelClient.CITIZEN_LAYER));
        shadowRadius = 0.35F;
    }

    @Override
    public void render(Citizen entity, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (snapshotLevel.get() != minecraft.level) {
            snapshots.clear();
            snapshotLevel = new java.lang.ref.WeakReference<>(minecraft.level);
        }
        shadowRadius = 0.35F * entity.getScale() * entity.getAgeScale();
        if (!entity.isInvisible()) {
            var state = entity.citizenState();
            var appearance = state.appearance();
            var cached = snapshots.get(entity);
            long generation = ClientGarmentAssets.INSTANCE.generation();
            if (cached == null || cached.generation() != generation || cached.hairGeneration != ClientCitizenAssets.INSTANCE.generation()
                    || !cached.appearance.equals(appearance)
                    || (cached.revision != state.revision() && !cached.snapshot.matches(state.loadout()))) {
                var source = new LoadoutRenderSnapshot(state.loadout(), appearance.armProfile(), appearance.chestProfile());
                if (cached != null) FlexibleGeometryCache.forget(cached.snapshot());
                var previous = cached;
                cached = new CachedLoadout(generation, source, appearance, model);
                if (previous != null) {
                    cached.lod = previous.lod;
                    cached.reflectionLods = previous.reflectionLods;
                }
                snapshots.put(entity, cached);
            }
            cached.revision = state.revision();
            var snapshot = cached.snapshot();
            var mirrors = com.rexhub.createapparel.client.mirror.MirrorRenderManager.INSTANCE;
            boolean reflection = mirrors.isRenderingReflection();
            int lod = 0;
            if (previewDepth == 0) {
                var config = com.rexhub.createapparel.config.ModConfigs.CLIENT;
                int previous = cached.lod;
                if (reflection) {
                    if (cached.reflectionLods == null) cached.reflectionLods = new WeakHashMap<>();
                    previous = cached.reflectionLods.getOrDefault(mirrors.reflectionViewKey(), -1);
                }
                lod = com.rexhub.createapparel.client.garment.CitizenRenderLod.select(previous,
                        (reflection ? mirrors.reflectionCamera() : minecraft.gameRenderer.getMainCamera()).getPosition().distanceTo(entity.position()),
                        config.citizenLod0Distance.get(), config.citizenLod1Distance.get(), config.citizenLod2Distance.get(), config.citizenLodHysteresis.get());
                if (reflection) cached.reflectionLods.put(mirrors.reflectionViewKey(), lod);
                else cached.lod = lod;
            }
            int overlay = LivingEntityRenderer.getOverlayCoords(entity, 0);
            model.apply(entity, partialTick);
            var frame = new ApparelRenderFrame(cached.equipment, model, lod);
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot)));
            float scale = CitizenModel.BODY_SCALE * entity.getScale() * entity.getAgeScale();
            poseStack.scale(-scale, -scale, scale);
            poseStack.translate(0, -1.5, 0);
            var materials = lod > 0 && previewDepth == 0 ? CitizenMaterials.wrap(buffer) : buffer;
            CommonGarmentRenderer.renderHumanoidSupport(cached.body, model, appearance.armProfile(), appearance.skinTone().tintRgb(),
                    poseStack, materials, light, overlay, frame.pose());
            CommonGarmentRenderer.renderHumanoidSupport(cached.underwear, model, appearance.armProfile(), 0xFFFFFF,
                    poseStack, materials, light, overlay, frame.pose());
            var style = cached.hair;
            var vertices = CitizenMaterials.head(materials, CitizenTextureCache.get(appearance, style));
            model.head.render(poseStack, vertices, light, overlay);
            boolean covered = cached.parts.covered;
            if (style.hatPolicy().showHat(covered)) model.hat.render(poseStack, vertices, light, overlay);
            if (style.hatPolicy().showExtra(covered)) style.geometry().ifPresent(extra ->
                    extra.renderHeadAttached(poseStack, vertices, light, overlay, model.head, style.hatPolicy().showHat(covered)));
            CommonGarmentRenderer.renderCitizen(cached.parts, frame, snapshot, model, poseStack, materials, light, overlay);
            var display = entity.shoppingVisual().item();
            var main = display.isEmpty() ? entity.getMainHandItem() : display;
            boolean left = entity.getMainArm() == HumanoidArm.LEFT;
            if (!main.isEmpty()) hand(entity, main, left, poseStack, buffer, light);
            if (!entity.getOffhandItem().isEmpty()) hand(entity, entity.getOffhandItem(), !left, poseStack, buffer, light);
            poseStack.popPose();
        }
        super.render(entity, yaw, partialTick, poseStack, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Citizen entity) {
        var appearance = entity.citizenState().appearance();
        return CitizenTextureCache.get(appearance, ClientCitizenAssets.INSTANCE.resolve(appearance.hairStyleId()));
    }

    private static final class CachedLoadout {
        private long revision;
        private final long generation, hairGeneration;
        private final CitizenAppearance appearance;
        private final CitizenHairStyle hair;
        private final List<ClientGarmentAssets.ResolvedSupportPart> body, underwear;
        private final CommonGarmentRenderer.CitizenParts parts;
        private final ApparelRenderFrame.Equipment equipment;
        private final LoadoutRenderSnapshot snapshot;
        private int lod = -1;
        private java.util.WeakHashMap<Object, Integer> reflectionLods;
        private CachedLoadout(long generation, LoadoutRenderSnapshot snapshot, CitizenAppearance appearance, CitizenModel model) {
            this.generation = generation;
            this.snapshot = snapshot;
            this.appearance = appearance;
            hairGeneration = ClientCitizenAssets.INSTANCE.generation();
            hair = ClientCitizenAssets.INSTANCE.resolve(appearance.hairStyleId());
            equipment = new ApparelRenderFrame.Equipment(snapshot::garment);
            parts = new CommonGarmentRenderer.CitizenParts(model, snapshot);
            body = ClientGarmentAssets.INSTANCE.resolveBody(appearance.armProfile(), appearance.chestProfile()).orElse(List.of());
            underwear = ClientGarmentAssets.INSTANCE.resolveDefaultUnderwear(appearance.chestProfile(),
                    snapshot.garment(GarmentSlot.INNER_TOP).isEmpty() && snapshot.garment(GarmentSlot.TOP).isEmpty(),
                    snapshot.garment(GarmentSlot.INNER_BOTTOM).isEmpty()).orElse(List.of());
        }
        private long generation() { return generation; }
        private LoadoutRenderSnapshot snapshot() { return snapshot; }
    }
    public void forget(Citizen entity) {
        var previous = snapshots.remove(entity);
        if (previous != null) FlexibleGeometryCache.forget(previous.snapshot());
    }

    public static void withPreview(Runnable render) {
        com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();
        previewDepth++;
        try { render.run(); } finally { previewDepth--; }
    }

    private void hand(Citizen entity, ItemStack item, boolean left, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        var arm = left ? net.minecraft.world.entity.HumanoidArm.LEFT : net.minecraft.world.entity.HumanoidArm.RIGHT;
        model.translateToHand(arm, pose);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate((left ? -1 : 1) / 16.0, 0.125, -0.625);
        if (arm == entity.getMainArm()) model.positionMeal(pose, arm, entity.shoppingVisual().motion());
        net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(
                entity, item,
                left ? net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                        : net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, left, pose, buffers, light);
        pose.popPose();
    }
}
