package com.rexhub.createapparel.citizen.population;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rexhub.createapparel.apparel.ArmorVisibilitySlot;
import com.rexhub.createapparel.apparel.ChestProfile;
import com.rexhub.createapparel.apparel.SkinTone;
import com.rexhub.createapparel.client.apparel.ApparelRenderSnapshot;
import com.rexhub.createapparel.client.apparel.ClientApparelInventories;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class PlayerPoseRenderChecks {
    private PlayerPoseRenderChecks() { }

    static void run(TextureTarget target, Path output) throws Exception {
        checkRiding(target, output);
        checkVanillaActions(target, output);
        checkWalkingHem(target, output);
        boolean animator = ModList.get().isLoaded("playeranimator");
        boolean tacz = ModList.get().isLoaded("tacz");
        if (animator && ModList.get().isLoaded("bendylib")) checkBends(target, output);
        if (animator) checkModClips(target, output);
        if (ModList.get().isLoaded("player_animation_library")) PalRenderChecks.run(target, output);
        if (animator && tacz) checkGunAnimations(target, output);
        com.mojang.logging.LogUtils.getLogger().info("PLAYER_POSE_PASSED riding=true armor=true playerAnimator={} tacz={}", animator, tacz);
    }

    static ApparelRenderSnapshot snapshot(net.minecraft.client.player.AbstractClientPlayer player, int index) {
        var clothes = EnvelopeRenderClientChecks.outfit(index);
        var contents = Arrays.stream(GarmentSlot.values())
                .map(slot -> clothes.getStackInSlot(slot.ordinal())).toList();
        return ClientApparelInventories.previewSnapshot(player, contents, Map.of(), ChestProfile.FLAT, SkinTone.NATURAL);
    }

    private static void checkVanillaActions(TextureTarget target, Path output) throws Exception {
        var mc = Minecraft.getInstance();
        for (String action : List.of("standing", "walk", "sprint", "sneak", "jump", "fall",
                "swim", "crawl", "elytra", "bow", "crossbow", "shield", "attack")) {
            RemotePlayer player = new RemotePlayer(mc.level, mc.player.getGameProfile()) {
                @Override public float getSwimAmount(float partial) { return getPose() == Pose.SWIMMING ? 1 : 0; }
                @Override public int getFallFlyingTicks() { return isFallFlying() ? 12 : 0; }
                @Override public boolean isFallFlying() { return getPose() == Pose.FALL_FLYING; }
            };
            var renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
            player.setOnGround(true);
            switch (action) {
                case "walk", "sprint" -> {
                    player.setSprinting(action.equals("sprint"));
                    player.walkAnimation.update(player.isSprinting() ? 1 : .5F, 1);
                }
                case "sneak" -> player.setPose(Pose.CROUCHING);
                case "jump", "fall" -> {
                    player.setOnGround(false);
                    player.setDeltaMovement(0, action.equals("fall") ? -.4 : .4, 0);
                }
                case "swim", "crawl" -> {
                    player.setPose(Pose.SWIMMING);
                    player.setSwimming(action.equals("swim"));
                }
                case "elytra" -> {
                    player.setPose(Pose.FALL_FLYING);
                    player.setDeltaMovement(0, -.2, .8);
                }
                case "bow", "crossbow", "shield" -> {
                    var item = action.equals("bow") ? Items.BOW : action.equals("crossbow") ? Items.CROSSBOW : Items.SHIELD;
                    player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
                    player.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
                }
                case "attack" -> player.oAttackAnim = player.attackAnim = .45F;
            }
            var outfits = switch (action) {
                case "standing", "walk", "sprint", "sneak" -> new int[]{5, 10, 11, 12, 13, 14, 15};
                default -> new int[]{5};
            };
            for (int index : outfits) {
                var snapshot = snapshot(player, index);
                for (int angle : new int[]{0, 90, 180}) {
                    drawPlayer(target, player, renderer, snapshot, angle);
                    try (var image = Screenshot.takeScreenshot(target)) {
                        String suffix = index == 5 ? "" : "-" + index;
                        image.writeToFile(output.resolve("player-" + action + suffix + "-" + angle + ".png"));
                    }
                }
            }
        }
    }

    private static void checkWalkingHem(TextureTarget target, Path output) throws Exception {
        var mc = Minecraft.getInstance();
        var player = new RemotePlayer(mc.level, mc.player.getGameProfile());
        var renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
        player.setOnGround(true);
        var clothes = snapshot(player, 9);
        for (int tick = 0; tick <= 7; tick++) {
            if (tick > 0) player.walkAnimation.update(.7F, 1);
            if (tick != 0 && tick != 2 && tick != 7) continue;
            for (int angle : new int[]{0, 90, 180}) {
                drawPlayer(target, player, renderer, clothes, angle);
                var model = renderer.getModel();
                if (tick != 0 && model.rightLeg.xRot * model.leftLeg.xRot >= 0)
                    throw new AssertionError("Expected alternating legs during walk");
                try (var image = Screenshot.takeScreenshot(target)) {
                    image.writeToFile(output.resolve("walk-hem-" + tick + "-" + angle + ".png"));
                }
            }
        }
    }

    private static void checkRiding(TextureTarget target, Path output) throws Exception {
        var mc = Minecraft.getInstance();
        var player = new RemotePlayer(mc.level, mc.player.getGameProfile());
        var renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
        for (int index : new int[]{0, 1, 2, 5, 7, 9, 10, 11, 12, 13, 14, 15}) {
            var snapshot = snapshot(player, index);
            drawPlayer(target, player, renderer, snapshot, 0);
            int[] standing = pixels(target);
            for (var type : List.of(EntityType.BOAT, EntityType.HORSE, EntityType.MINECART)) {
                var mount = Objects.requireNonNull(type.create(mc.level));
                if (!player.startRiding(mount, true)) throw new AssertionError("Cannot mount " + type);
                for (int angle : new int[]{0, 90, 180}) {
                    drawPlayer(target, player, renderer, snapshot, angle);
                    var model = renderer.getModel();
                    if (!model.riding || model.leftLeg.xRot > -1 || model.rightLeg.xRot > -1)
                        throw new AssertionError("Missing seated pose on " + type);
                    try (var image = Screenshot.takeScreenshot(target)) {
                        image.writeToFile(output.resolve(type.getDescriptionId() + "-" + index + "-" + angle + ".png"));
                        if ((index == 10 || index == 11 || index == 14 || index == 15) && angle == 90) {
                            // Sample the closed blue coat below the arm and above the seat.
                            for (int y = 153; y <= 182; y++) for (int x = 105; x < 150; x++) {
                                int color = image.getPixelRGBA(x, y);
                                int red = color & 255, green = color >> 8 & 255, blue = color >> 16 & 255;
                                if (red > 1.6F * Math.max(green, blue))
                                    throw new AssertionError("Jacket through coat on " + type + " outfit " + index
                                            + " at " + x + "," + y);
                            }
                        }
                    }
                }
                if (index == 7) {
                    player.setItemSlot(EquipmentSlot.CHEST,
                            new ItemStack(Items.DIAMOND_CHESTPLATE));
                    drawPlayer(target, player, renderer, snapshot, 0);
                    int[] hidden = pixels(target);
                    snapshot.predictArmorVisibility(ArmorVisibilitySlot.CHESTPLATE, true);
                    drawPlayer(target, player, renderer, snapshot, 0);
                    if (Arrays.equals(hidden, pixels(target))) throw new AssertionError("Missing chestplate");
                    snapshot.predictArmorVisibility(ArmorVisibilitySlot.CHESTPLATE, false);
                    drawPlayer(target, player, renderer, snapshot, 0);
                    if (!Arrays.equals(hidden, pixels(target))) throw new AssertionError("Armor changed apparel");
                    player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
                }
                player.stopRiding();
                drawPlayer(target, player, renderer, snapshot, 0);
                if (renderer.getModel().riding || Math.abs(renderer.getModel().leftLeg.xRot) > .001F
                        || !Arrays.equals(standing, pixels(target)))
                    throw new AssertionError("Riding pose retained after dismount");
            }
        }
    }

    static int[] pixels(TextureTarget target) {
        try (var image = Screenshot.takeScreenshot(target)) {
            int[] pixels = new int[image.getWidth() * image.getHeight()];
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
                pixels[y * image.getWidth() + x] = image.getPixelRGBA(x, y);
            return pixels;
        }
    }

    private static void checkBends(TextureTarget target, Path output) throws Exception {
        var mc = Minecraft.getInstance();
        var player = new RemotePlayer(mc.level, mc.player.getGameProfile());
        var renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
        var api = Class.forName("dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess");
        var stack = api.getMethod("getPlayerAnimLayer", net.minecraft.client.player.AbstractClientPlayer.class)
                .invoke(null, player);
        var animation = Class.forName("dev.kosmx.playerAnim.api.layered.IAnimation");
        var vector = Class.forName("dev.kosmx.playerAnim.core.util.Vec3f")
                .getConstructor(float.class, float.class, float.class);
        var poses = Map.of("rightArm", vector.newInstance(.31F, -1.25F, 0F),
                "leftArm", vector.newInstance(-.22F, -.72F, 0F),
                "rightLeg", vector.newInstance(.21F, 1.06F, 0F),
                "leftLeg", vector.newInstance(-.19F, .56F, 0F),
                "body", vector.newInstance(.16F, .62F, 0F));
        var clip = java.lang.reflect.Proxy.newProxyInstance(animation.getClassLoader(), new Class<?>[]{animation},
                (self, method, args) -> switch (method.getName()) {
                    case "isActive" -> true;
                    case "get3DTransform" -> args[1].toString().equals("BEND") ? poses.getOrDefault(args[0], args[3]) : args[3];
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> null;
                });
        var clothes = snapshot(player, 7);
        drawPlayer(target, player, renderer, clothes, 90);
        int[] rest = pixels(target);
        stack.getClass().getMethod("addAnimLayer", int.class, animation).invoke(stack, 1000000, clip);
        int count = 0;
        try {
            for (int index : new int[]{7, 8, 10, 0}) for (int angle : new int[]{0, 90, 180}) {
                drawPlayer(target, player, renderer, snapshot(player, index), angle);
                try (var image = Screenshot.takeScreenshot(target)) {
                    image.writeToFile(output.resolve("bend-" + index + "-" + angle + ".png"));
                }
                if (index == 7 && angle == 90 && Arrays.equals(rest, pixels(target)))
                    throw new AssertionError("Bend did not affect apparel");
            }
            var model = renderer.getModel();
            var pose = new com.rexhub.createapparel.client.garment.HumanoidRenderPose(model);
            com.rexhub.createapparel.client.garment.BendyLibCompat.capture(player, pose);
            for (var part : List.of(model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg)) {
                var bend = pose.bend(part);
                if (bend == null) throw new AssertionError("Missing playerAnimator bend");
                count += compareBend(part, bend);
            }
        } finally {
            stack.getClass().getMethod("removeLayer", animation).invoke(stack, clip);
        }
        drawPlayer(target, player, renderer, clothes, 90);
        if (!Arrays.equals(rest, pixels(target))) throw new AssertionError("Retained bend after animation stopped");
        com.mojang.logging.LogUtils.getLogger().info("APPAREL_BEND_PASSED vertices={} restored=true", count);
    }

    private static void checkModClips(TextureTarget target, Path output) throws Exception {
        var mc = Minecraft.getInstance();
        var player = new RemotePlayer(mc.level, mc.player.getGameProfile());
        var renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
        var api = Class.forName("dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess");
        var stack = api.getMethod("getPlayerAnimLayer", net.minecraft.client.player.AbstractClientPlayer.class)
                .invoke(null, player);
        var animation = Class.forName("dev.kosmx.playerAnim.api.layered.IAnimation");
        checkModClips(target, output, player, renderer, animation, stack);
        var camera = mc.options.getCameraType();
        try {
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            checkModClips(target, output, mc.player, (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(mc.player),
                    animation, api.getMethod("getPlayerAnimLayer", net.minecraft.client.player.AbstractClientPlayer.class).invoke(null, mc.player));
        } finally {
            mc.options.setCameraType(camera);
        }
    }

    private static void checkModClips(TextureTarget target, Path output, net.minecraft.client.player.AbstractClientPlayer player,
                                      PlayerRenderer renderer, Class<?> animation, Object stack) throws Exception {
        var format = Class.forName("dev.kosmx.playerAnim.core.data.gson.AnimationJson");
        var type = (java.lang.reflect.Type) format.getMethod("getListedTypeToken").invoke(null);
        var gson = new com.google.gson.GsonBuilder().registerTypeAdapter(type, format.getConstructor().newInstance()).create();
        var play = Class.forName("dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer").getConstructor(
                Class.forName("dev.kosmx.playerAnim.core.data.KeyframeAnimation"), int.class);
        var masked = new java.util.HashSet<String>();
        var clips = Map.of("bettercombat:player_animations/dual_handed_slash_cross.json", 12,
                "combat_roll:player_animations/roll.json", 4, "emotecraft:emotes/clap.json", 12);
        for (var entry : clips.entrySet()) {
            var id = ResourceLocation.parse(entry.getKey());
            if (!ModList.get().isLoaded(id.getNamespace())) continue;
            var resource = Minecraft.getInstance().getResourceManager().getResourceOrThrow(id);
            Object clip;
            try (var reader = resource.openAsReader()) {
                List<?> frames = gson.fromJson(reader, type);
                clip = play.newInstance(frames.get(0), entry.getValue());
            }
            drawPlayer(target, player, renderer, snapshot(player, 7), 0);
            var baseline = pixels(target);
            var model = renderer.getModel();
            var reference = parts(model);
            stack.getClass().getMethod("addAnimLayer", int.class, animation).invoke(stack, 1000000, clip);
            try {
                for (int angle : new int[]{0, 90, 180}) {
                    drawPlayer(target, player, renderer, snapshot(player, 7), angle);
                    if (angle == 0 && Arrays.equals(baseline, pixels(target))) {
                        if (!ModList.get().isLoaded("cpa") || !Arrays.equals(reference, parts(model)))
                            throw new AssertionError("Inactive clip " + id + " before=" + Arrays.toString(reference)
                                    + " after=" + Arrays.toString(parts(model)));
                        com.mojang.logging.LogUtils.getLogger().warn("APPAREL_CLIP_MASKED player={} clip={} finalModelUnchanged=true",
                                player.getClass().getSimpleName(), id);
                        masked.add(id.toString());
                    }
                    try (var image = Screenshot.takeScreenshot(target)) {
                        image.writeToFile(output.resolve("bend-" + player.getClass().getSimpleName() + "-" + id.getNamespace() + "-" + angle + ".png"));
                    }
                }
            } finally {
                stack.getClass().getMethod("removeLayer", animation).invoke(stack, clip);
            }
        }
        com.mojang.logging.LogUtils.getLogger().info("APPAREL_MOD_CLIPS_PASSED player={} clips={}", player.getClass().getSimpleName(), clips.keySet().stream().filter(id -> !masked.contains(id) && ModList.get().isLoaded(ResourceLocation.parse(id).getNamespace())).toList());
    }

    private static float[] parts(net.minecraft.client.model.HumanoidModel<?> model) {
        float[] result = new float[36];
        int i = 0;
        for (var part : List.of(model.head, model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg)) {
            result[i++] = part.x;
            result[i++] = part.y;
            result[i++] = part.z;
            result[i++] = part.xRot;
            result[i++] = part.yRot;
            result[i++] = part.zRot;
        }
        return result;
    }

    private static int compareBend(net.minecraft.client.model.geom.ModelPart part,
                                   com.rexhub.createapparel.client.garment.PartBend bend) throws Exception {
        var cube = Class.forName("io.github.kosmx.bendylib.ModelPartAccessor")
                .getMethod("getCuboid", net.minecraft.client.model.geom.ModelPart.class, int.class).invoke(null, part, 0);
        var active = (net.minecraft.util.Tuple<?, ?>) Class.forName("io.github.kosmx.bendylib.MutableCuboid")
                .getMethod("getActiveMutator").invoke(cube);
        var positions = new java.util.ArrayList<>();
        var consumer = (java.util.function.Consumer<Object>) positions::add;
        active.getB().getClass().getMethod("iteratePositions", java.util.function.Consumer.class).invoke(active.getB(), consumer);
        var vertex = Class.forName("io.github.kosmx.bendylib.impl.IPosWithOrigin");
        var origin = vertex.getMethod("getOriginalPos");
        var deformed = vertex.getMethod("getPos");
        if (positions.isEmpty()) throw new AssertionError("No reference positions");
        for (Object p : positions) {
            var actual = (org.joml.Vector3f) origin.invoke(p);
            bend.transform(actual);
            var expected = (org.joml.Vector3f) deformed.invoke(p);
            if (!actual.isFinite() || !expected.equals(actual, .0001F))
                throw new AssertionError("Bend mismatch at " + origin.invoke(p) + " expected " + expected + " got " + actual);
        }
        return positions.size();
    }

    private static void checkGunAnimations(TextureTarget target, Path output) throws Exception {
        var mc = Minecraft.getInstance();
        var player = new RemotePlayer(mc.level, mc.player.getGameProfile());
        var renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
        var builder = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
        var gun = builder.getMethod("create").invoke(null);
        builder.getMethod("setId", ResourceLocation.class).invoke(gun, ResourceLocation.parse("tacz:m4a1"));
        var stack = (ItemStack) builder.getMethod("build").invoke(gun);
        player.setItemSlot(EquipmentSlot.MAINHAND, stack);
        var display = ((java.util.Optional<?>) Class.forName("com.tacz.guns.api.TimelessAPI")
                .getMethod("getGunDisplay", ItemStack.class).invoke(null, stack)).orElseThrow();
        var manager = Class.forName("com.tacz.guns.compat.playeranimator.animation.AnimationManager");
        var compat = Class.forName("com.tacz.guns.compat.playeranimator.PlayerAnimatorCompat");
        var access = Class.forName("dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess");
        var playerType = net.minecraft.client.player.AbstractClientPlayer.class;
        var layer = access.getMethod("getPlayerAnimLayer", playerType).invoke(null, player);
        var tick = layer.getClass().getMethod("tick");
        for (int index : new int[]{1, 0, 5, 7, 8, 9, 10, 11, 12, 13, 14, 15}) {
            var snapshot = snapshot(player, index);
            drawPlayer(target, player, renderer, snapshot, 0);
            for (String clip : List.of("hold", "walk", "run", "crouch_walk", "aim", "normal_fire", "reload")) {
                boolean once = clip.equals("normal_fire") || clip.equals("reload");
                var method = manager.getMethod(once ? "playOnceAnimation" : "playLoopAnimation",
                        playerType, display.getClass(), ResourceLocation.class, String.class);
                method.invoke(null, player, display, compat.getField(once ? "ONCE_UPPER_ANIMATION"
                        : "LOOP_UPPER_ANIMATION").get(null), clip + "_upper");
                if (!once) method.invoke(null, player, display, compat.getField("LOWER_ANIMATION").get(null),
                        (clip.equals("aim") ? "hold" : clip) + "_lower");
                for (int i = 0; i < (clip.equals("normal_fire") ? 2 : 10); i++) tick.invoke(layer);
                for (int angle : new int[]{0, 90, 180}) {
                    drawPlayer(target, player, renderer, snapshot, angle);
                    var model = renderer.getModel();
                    if (!Float.isFinite(model.body.yRot) || Math.abs(model.body.yRot) < .01F)
                        throw new AssertionError("Missing TaCZ torso motion for " + clip);
                    try (var image = Screenshot.takeScreenshot(target)) {
                        image.writeToFile(output.resolve("tacz-" + clip + "-" + index + "-" + angle + ".png"));
                    }
                }
                if (clip.equals("aim")) {
                    for (int pitch : new int[]{-40, 40}) {
                        player.xRotO = pitch;
                        player.setXRot(pitch);
                        drawPlayer(target, player, renderer, snapshot, 90);
                        try (var image = Screenshot.takeScreenshot(target)) {
                            image.writeToFile(output.resolve("tacz-pitch-" + pitch + "-" + index + ".png"));
                        }
                    }
                    player.xRotO = 0;
                    player.setXRot(0);
                    if (!player.startRiding(Objects.requireNonNull(EntityType.HORSE.create(mc.level)), true))
                        throw new AssertionError("Cannot mount while aiming");
                    manager.getMethod("playLowerAnimation", playerType, display.getClass(), float.class)
                            .invoke(null, player, display, 0F);
                    for (int i = 0; i < 10; i++) tick.invoke(layer);
                    drawPlayer(target, player, renderer, snapshot, 90);
                    try (var image = Screenshot.takeScreenshot(target)) {
                        image.writeToFile(output.resolve("tacz-riding-" + index + ".png"));
                    }
                    player.stopRiding();
                    manager.getMethod("playLowerAnimation", playerType, display.getClass(), float.class)
                            .invoke(null, player, display, 0F);
                    for (int i = 0; i < 10; i++) tick.invoke(layer);
                    drawPlayer(target, player, renderer, snapshot, 90);
                    if (renderer.getModel().leftLeg.xRot < -1 || renderer.getModel().rightLeg.xRot < -1)
                        throw new AssertionError("TaCZ seated legs retained after lower-body clip changed");
                }
                if (once) for (int i = 0; i < 60; i++) tick.invoke(layer);
            }
        }
        player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        manager.getMethod("stopAllAnimation", playerType).invoke(null, player);
        for (int i = 0; i < 12; i++) tick.invoke(layer);
        var empty = ClientApparelInventories.previewSnapshot(player,
                java.util.Collections.nCopies(GarmentSlot.values().length, ItemStack.EMPTY), Map.of(),
                ChestProfile.FLAT, SkinTone.NATURAL);
        drawPlayer(target, player, renderer, empty, 0);
        if (Math.abs(renderer.getModel().body.yRot) > .001F) throw new AssertionError("TaCZ pose retained");
    }

    static void drawPlayer(TextureTarget target, net.minecraft.client.player.AbstractClientPlayer player, PlayerRenderer renderer,
                                   ApparelRenderSnapshot snapshot, int angle) {
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.enableDepthTest();
        var pose = new PoseStack();
        boolean flying = player.isFallFlying();
        float scale = flying ? 90 : player.getPose() == Pose.SWIMMING ? 105 : 130;
        pose.translate(flying && angle == 90 ? 48 : 128, flying ? 160 : 260, 0);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.YP.rotationDegrees(angle));
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        ClientApparelInventories.withPreview(snapshot, () ->
                renderer.render(player, 0, .5F, pose, buffers, LightTexture.FULL_BRIGHT));
        buffers.endBatch();
    }
}
