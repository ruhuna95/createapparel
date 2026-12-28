package com.rexhub.createapparel.citizen.population;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.rexhub.createapparel.client.garment.HumanoidRenderPose;
import com.rexhub.createapparel.client.garment.PalPose;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import com.zigythebird.playeranimcore.enums.PlayState;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static com.rexhub.createapparel.citizen.population.PlayerPoseRenderChecks.*;

final class PalRenderChecks {
    static void run(TextureTarget target, Path output) throws Exception {
        var mc = Minecraft.getInstance();
        for (AbstractClientPlayer player : List.of(mc.player, new RemotePlayer(mc.level, mc.player.getGameProfile()))) {
            var renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
            var manager = PlayerAnimationAccess.getPlayerAnimManager(player);
            var outfit = snapshot(player, 10);
            drawPlayer(target, player, renderer, outfit, 90);
            var base = pixels(target);
            var clip = new IAnimation() {
                float bend = -.8F;
                final FirstPersonConfiguration config = new FirstPersonConfiguration().setShowRightArm(true).setShowLeftArm(false);
                public boolean isActive() { return true; }
                public FirstPersonMode getFirstPersonMode() { return FirstPersonMode.THIRD_PERSON_MODEL; }
                public FirstPersonConfiguration getFirstPersonConfiguration() { return config; }
                public PlayerAnimBone get3DTransform(PlayerAnimBone bone) {
                    if (bone.getName().equals("right_arm")) {
                        bone.positionY = 3;
                        bone.rotX = -.6F;
                        bone.bend = bend;
                    }
                    if (bone.getName().equals("torso")) bone.bend = bend * -.5F;
                    return bone;
                }
            };
            manager.addAnimLayer(1000000, clip);
            try {
                drawPlayer(target, player, renderer, outfit, 90);
                var model = renderer.getModel();
                var pose = new HumanoidRenderPose(model);
                boolean bent = PalPose.capture(pose);
                if (bent != ModList.get().isLoaded("bendable_cuboids")
                        || Math.abs(model.rightArm.xRot + .6F) > .0001F
                        || Math.abs(pose.local(model.rightArm).pose().m31() - model.rightArm.getInitialPose().y + 3) > .0001F
                        || Arrays.equals(base, pixels(target))) throw new AssertionError("PAL composite pose");
                var full = pixels(target);
                clip.bend = 0;
                drawPlayer(target, player, renderer, outfit, 90);
                if (Arrays.equals(full, pixels(target)) == bent) throw new AssertionError("Skin and garment bend disagree");
                if (player == mc.player) {
                    FirstPersonMode.setFirstPersonPass(true);
                    try {
                        for (boolean right : new boolean[]{true, false}) {
                            clip.config.setShowRightArm(right).setShowLeftArm(!right);
                            drawPlayer(target, player, renderer, outfit, 0);
                            var dressed = pixels(target);
                            int min = 256, max = -1;
                            for (int i = 0; i < dressed.length; i++) if (dressed[i] != dressed[0]) {
                                min = Math.min(min, i % 256);
                                max = Math.max(max, i % 256);
                            }
                            com.mojang.logging.LogUtils.getLogger().info("PAL_ARM right={} min={} max={}", right, min, max);
                            try (var image = Screenshot.takeScreenshot(target)) {
                                image.writeToFile(output.resolve("pal-arm-" + (right ? "right" : "left") + ".png"));
                            }
                            if (max < min || max - min >= 115 || (min + max < 256) != right)
                                throw new AssertionError("PAL first-person arm selection " + min + ".." + max);
                            drawPlayer(target, player, renderer, snapshot(player, 7), 0);
                            if (Arrays.equals(dressed, pixels(target))) throw new AssertionError("Missing PAL first-person garments");
                        }
                    } finally {
                        FirstPersonMode.setFirstPersonPass(false);
                    }
                    com.mojang.logging.LogUtils.getLogger().info("PAL_FIRST_PERSON_PASSED arms=both bend={}", bent);
                }
            } finally {
                manager.removeLayer(clip);
            }
            drawPlayer(target, player, renderer, outfit, 90);
            var reset = new HumanoidRenderPose(renderer.getModel());
            if (!ModList.get().isLoaded("cpa") && PalPose.capture(reset)) throw new AssertionError("PAL retained bend");
            for (var name : List.of("cpa:walking_animation", "takeaseat:buttsit")) {
                var id = ResourceLocation.parse(name);
                if (!ModList.get().isLoaded(id.getNamespace())) continue;
                var controller = new PlayerAnimationController(player, (self, state, setter) -> PlayState.STOP);
                manager.addAnimLayer(1000000, controller);
                try {
                    if (!controller.triggerAnimation(id)) throw new AssertionError(name);
                    for (int i = 0; i < (name.startsWith("cpa") ? 4 : 15); i++) {
                        ((com.zigythebird.playeranim.accessors.IAnimatedPlayer) player).playerAnimLib$getAnimProcessor().handleAnimations(0, true);
                    }
                    drawPlayer(target, player, renderer, outfit, 90);
                    if (!controller.isActive() || Arrays.equals(base, pixels(target))) throw new AssertionError(name);
                    try (var image = Screenshot.takeScreenshot(target)) {
                        image.writeToFile(output.resolve(id.getPath() + "-" + player.getClass().getSimpleName() + ".png"));
                    }
                } finally {
                    manager.removeLayer(controller);
                }
            }
        }
        com.mojang.logging.LogUtils.getLogger().info("PAL_POSE_PASSED local=true remote=true");
    }
}
