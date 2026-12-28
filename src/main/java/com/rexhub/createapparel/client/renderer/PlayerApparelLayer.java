package com.rexhub.createapparel.client.renderer;

import com.rexhub.createapparel.client.garment.ApparelRenderFrame;
import com.rexhub.createapparel.client.garment.GarmentRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.apparel.ArmProfile;
import com.rexhub.createapparel.apparel.ChestProfile;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets;
import com.rexhub.createapparel.client.garment.BendyLibCompat;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;


final class PlayerApparelLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final boolean PAL = net.neoforged.fml.ModList.get().isLoaded("player_animation_library");
    private final boolean bendEnabled;

    PlayerApparelLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> renderer) {
        super(renderer);
        bendEnabled = BendyLibCompat.configureLayer(this);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        PlayerSkinRenderEvents.restore(player);
        if (player.isInvisible()) {
            return;
        }

        var snapshot = ClientApparelInventories.snapshot(player);
        var frame = new ApparelRenderFrame(snapshot::garment, getParentModel());
        // Both renderers have already composed the body matrix and local ModelPart transforms.
        boolean palBend = PAL && com.rexhub.createapparel.client.garment.PalPose.capture(frame.pose());
        if (bendEnabled && !palBend) BendyLibCompat.capture(player, frame.pose());
        ArmProfile armProfile = snapshot.armProfile();
        ChestProfile chestProfile = snapshot.chestProfile();
        int packedOverlay = LivingEntityRenderer.getOverlayCoords(player, 0.0F);
        if (snapshot.bodyMode()) {
            ClientGarmentAssets.INSTANCE.resolveBody(armProfile, chestProfile).ifPresent(parts ->
                    CommonGarmentRenderer.renderHumanoidSupport(
                            parts,
                            getParentModel(),
                            armProfile,
                            snapshot.skinTone().tintRgb(),
                            poseStack,
                            buffer,
                            packedLight,
                            packedOverlay, frame.pose()
                    )
            );
            boolean includeDefaultTop = snapshot.isEmpty(GarmentSlot.INNER_TOP) && snapshot.isEmpty(GarmentSlot.TOP);
            boolean includeDefaultBottom = snapshot.isEmpty(GarmentSlot.INNER_BOTTOM);
            ClientGarmentAssets.INSTANCE.resolveDefaultUnderwear(
                    chestProfile,
                    includeDefaultTop,
                    includeDefaultBottom
            ).ifPresent(parts ->
                    CommonGarmentRenderer.renderHumanoidSupport(
                            parts,
                            getParentModel(),
                            armProfile,
                            0xFFFFFF,
                            poseStack,
                            buffer,
                            packedLight,
                            packedOverlay, frame.pose()
                    )
            );
        }

        CommonGarmentRenderer.renderHumanoid(
                new GarmentRenderContext(getParentModel(), snapshot, 0, frame),
                poseStack, buffer, packedLight, packedOverlay);
    }
}
