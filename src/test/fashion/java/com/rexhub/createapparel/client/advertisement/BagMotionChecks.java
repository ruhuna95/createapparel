package com.rexhub.createapparel.client.advertisement;

import com.rexhub.createapparel.client.screen.SewingPatternScreen;
import com.rexhub.createapparel.commerce.ShoppingBags;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.InteractionHand;

import java.io.IOException;
import java.util.Objects;

final class BagMotionChecks {
    private BagMotionChecks() {}

    static boolean tick(Minecraft mc, int tick) throws IOException {
        var player = Objects.requireNonNull(mc.player);
        switch (tick) {
            case 0 -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.bobView().set(true);
                player.setXRot(0);
            }
            case 8 -> {
                if (!(player.getMainHandItem().getItem() instanceof ShoppingBags.Bag)
                        || !(player.getOffhandItem().getItem() instanceof ShoppingBags.Bag))
                    throw new AssertionError("Bags in both hands required");
                mc.options.keyUp.setDown(true);
            }
            case 26 -> {
                mc.options.keySprint.setDown(true);
                player.setSprinting(true);
            }
            case 44 -> {
                mc.options.keySprint.setDown(false);
                mc.options.keyUp.setDown(false);
                player.setYRot(92);
                player.setXRot(24);
            }
            case 54 -> player.swing(InteractionHand.MAIN_HAND);
            case 62 -> player.swing(InteractionHand.OFF_HAND);
            case 66 -> {
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> server.getPlayerList().getPlayers().getFirst().setGameMode(net.minecraft.world.level.GameType.SURVIVAL));
            }
            case 70 -> mc.setScreen(new InventoryScreen(player));
            case 78 -> {
                FashionClientChecks.screenshot("bag-inventory.png");
                mc.setScreen(null);
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    var subject = server.getPlayerList().getPlayers().getFirst();
                    subject.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                    subject.connection.teleport(.5, -60, 40, 0, 8);
                });
                mc.setScreen(new SewingPatternScreen(InteractionHand.MAIN_HAND));
            }
            case 90 -> {
                FashionClientChecks.screenshot("sewing-review.png");
                mc.setScreen(null);
                return true;
            }
        }
        if (tick == 7 || tick >= 12 && tick < 44 && tick % 3 == 0 || tick == 53 || tick == 57 || tick == 65) {
            if (tick == 24 && player.walkDist < .2F || tick == 39 && !player.isSprinting())
                throw new AssertionError("Missing locomotion at " + tick);
            FashionClientChecks.screenshot("bag-motion-" + tick + ".png");
        }
        return false;
    }
}
