package com.rexhub.createapparel.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import com.rexhub.createapparel.client.garment.FlatGarmentGeometry;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.client.renderer.CommonGarmentRenderer;
import com.rexhub.createapparel.commerce.Offer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.HashMap;
import java.util.Map;

final class ShopCards {
    static final int SIZE = 68;
    private static final int TAG_X = SIZE - ShopPriceTag.WIDTH - 3;
    private static final int TAG_Y = SIZE - ShopPriceTag.HEIGHT - 3;
    private record Preview(float scale, Vec3 center) {}
    private final Map<Integer, Preview> previews = new HashMap<>();
    private final Map<Integer, ShopPriceTag> tags = new HashMap<>();

    void clear() {
        previews.clear();
        tags.clear();
    }

    static boolean onPrice(double x, double y) {
        return x >= TAG_X && x < TAG_X + ShopPriceTag.WIDTH && y >= TAG_Y && y < TAG_Y + ShopPriceTag.HEIGHT;
    }

    void draw(GuiGraphics gui, int x, int y, Offer offer, boolean hovered, boolean onPrice) {
        gui.fill(x, y, x + 66, y + 66, hovered ? 0xffedd598 : 0xff373e46);
        gui.fillGradient(x + 1, y + 1, x + 65, y + 65, 0xff697885, 0xff424952);
        var sample = offer.goods().get(0).stack;
        var garment = ClientGarmentAssets.INSTANCE.resolve(sample);
        if (garment.isPresent()) {
            gui.flush();
            PoseStack pose = gui.pose();
            pose.pushPose();
            try {
                var preview = previews.computeIfAbsent(offer.source().line(), key -> {
                    var parts = garment.get().parts().stream().map(part -> part.model()).toList();
                    var bounds = FlatGarmentGeometry.cached(parts).originalBounds();
                    double dx = bounds.max().x() - bounds.min().x();
                    double dy = bounds.max().y() - bounds.min().y();
                    double dz = bounds.max().z() - bounds.min().z();
                    double w = dx * 0.94 + dz * 0.35;
                    double h = dy * 0.97 + (dx * 0.35 + dz * 0.94) * 0.26;
                    var center = garment.get().definition().defaultSlot() == GarmentSlot.FACE
                            ? ShopFacePreview.center(garment.get(), bounds.center()) : bounds.center();
                    return new Preview((float) (16 * Math.min(58 / w, 58 / h)), center);
                });
                pose.translate(x + 33, y + 33, 90);
                pose.scale(preview.scale(), preview.scale(), preview.scale());
                pose.mulPoseMatrix(new org.joml.Matrix4f().scaling(1, -1, 1));
                pose.mulPose(Axis.XP.rotationDegrees(15));
                pose.mulPose(Axis.YP.rotationDegrees(200));
                CommonGarmentRenderer.renderPreview(garment.get(), preview.center(), pose, gui.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                gui.flush();
            } finally { pose.popPose(); }
        } else gui.renderItem(sample, x + 25, y + 25);
        tags.computeIfAbsent(offer.source().line(), key -> new ShopPriceTag())
                .draw(gui, x + TAG_X, y + TAG_Y, offer, onPrice);
    }
}
