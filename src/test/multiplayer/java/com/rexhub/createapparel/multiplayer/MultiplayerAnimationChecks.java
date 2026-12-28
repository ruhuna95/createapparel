package com.rexhub.createapparel.multiplayer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import com.zigythebird.playeranim.accessors.IAnimatedPlayer;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.List;

final class MultiplayerAnimationChecks {
    private MultiplayerAnimationChecks() {}

    static void run(Minecraft mc, String role) throws Exception {
        var target = new TextureTarget(256, 320, true, Minecraft.ON_OSX);
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        var camera = mc.options.getCameraType();
        try {
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            view.identity().translate(0, 0, -2000);
            RenderSystem.applyModelViewMatrix();
            mc.gameRenderer.resetProjectionMatrix(new Matrix4f().setOrtho(0, 256, 320, 0, 1000, 3000));
            target.setClearColor(.12F, .15F, .18F, 1);
            MultiplayerProbe.require(mc.level.players().size() == 2, "Both players must be tracked");
            for (var player : mc.level.players()) {
                var name = role + "-" + (player == mc.player ? "self" : "other");
                MultiplayerProbe.require(ClientApparelInventories.snapshot(player).wearingGarments(), "Missing synchronized garments");
                if (ModList.get().isLoaded("playeranimator")) playerAnimator(mc, target, player, name);
                if (ModList.get().isLoaded("player_animation_library")) Pal.run(mc, target, player, name);
            }
        } finally {
            mc.options.setCameraType(camera);
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            mc.gameRenderer.resetProjectionMatrix(projection);
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static void playerAnimator(Minecraft mc, TextureTarget target, AbstractClientPlayer player, String name) throws Exception {
        var api = Class.forName("dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess");
        var stack = api.getMethod("getPlayerAnimLayer", AbstractClientPlayer.class).invoke(null, player);
        var animation = Class.forName("dev.kosmx.playerAnim.api.layered.IAnimation");
        var format = Class.forName("dev.kosmx.playerAnim.core.data.gson.AnimationJson");
        var type = (java.lang.reflect.Type) format.getMethod("getListedTypeToken").invoke(null);
        var gson = new com.google.gson.GsonBuilder().registerTypeAdapter(type, format.getConstructor().newInstance()).create();
        var play = Class.forName("dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer").getConstructor(
                Class.forName("dev.kosmx.playerAnim.core.data.KeyframeAnimation"), int.class);
        for (var key : List.of("bettercombat:player_animations/dual_handed_slash_cross.json", "emotecraft:emotes/clap.json")) {
            var id = ResourceLocation.parse(key);
            if (!ModList.get().isLoaded(id.getNamespace())) continue;
            var baseline = render(mc, target, player, name + "-base");
            Object clip;
            try (var reader = mc.getResourceManager().getResourceOrThrow(id).openAsReader()) {
                List<?> frames = gson.fromJson(reader, type);
                clip = play.newInstance(frames.getFirst(), 12);
            }
            stack.getClass().getMethod("addAnimLayer", int.class, animation).invoke(stack, 1000000, clip);
            try {
                verify(mc, target, player, name, baseline, id);
            } finally {
                stack.getClass().getMethod("removeLayer", animation).invoke(stack, clip);
            }
        }
    }

    private static final class Pal {
        private static void run(Minecraft mc, TextureTarget target, AbstractClientPlayer player, String name) throws Exception {
            var manager = PlayerAnimationAccess.getPlayerAnimManager(player);
            for (var key : List.of("cpa:walking_animation", "takeaseat:buttsit")) {
                var id = ResourceLocation.parse(key);
                if (!ModList.get().isLoaded(id.getNamespace())) continue;
                var baseline = render(mc, target, player, name + "-base-pal");
                var controller = new PlayerAnimationController(player, (self, state, setter) -> PlayState.STOP);
                manager.addAnimLayer(1000000, controller);
                try {
                    MultiplayerProbe.require(controller.triggerAnimation(id), key);
                    for (int tick = 0; tick < (key.startsWith("cpa") ? 4 : 15); tick++)
                        ((IAnimatedPlayer) player).playerAnimLib$getAnimProcessor().handleAnimations(0, true);
                    verify(mc, target, player, name, baseline, id);
                } finally {
                    manager.removeLayer(controller);
                }
            }
        }
    }

    private static void verify(Minecraft mc, TextureTarget target, AbstractClientPlayer player, String name,
                               int[] baseline, ResourceLocation id) throws Exception {
        boolean changed = !Arrays.equals(baseline, render(mc, target, player, name + "-" + id.getNamespace()));
        com.mojang.logging.LogUtils.getLogger().info("MP_ANIMATION view={} id={} changed={}", name, id, changed);
        MultiplayerProbe.require(changed || (ModList.get().isLoaded("cpa") && id.getNamespace().equals("emotecraft")),
                "Unchanged pose " + name + " " + id);
    }

    private static int[] render(Minecraft mc, TextureTarget target, AbstractClientPlayer player, String name) throws Exception {
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        var pose = new PoseStack();
        pose.translate(128, 270, 0);
        pose.scale(110, -110, 110);
        var buffers = mc.renderBuffers().bufferSource();
        mc.getEntityRenderDispatcher().getRenderer(player).render(player, 0, .5F, pose, buffers, LightTexture.FULL_BRIGHT);
        buffers.endBatch();
        try (var image = Screenshot.takeScreenshot(target)) {
            image.writeToFile(MultiplayerProbe.ROOT.resolve(name + ".png"));
            var pixels = new int[256 * 320];
            for (int i = 0; i < pixels.length; i++) pixels[i] = image.getPixelRGBA(i % 256, i / 256);
            return pixels;
        }
    }
}
