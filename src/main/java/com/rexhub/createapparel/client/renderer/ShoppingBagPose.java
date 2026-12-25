package com.rexhub.createapparel.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ShoppingBagPose {
    private ShoppingBagPose() {}

    public static void hang(PoseStack pose, Matrix3fc inverseView, int height, boolean firstPerson) {
        var hand = new Matrix3f(pose.last().pose());
        float determinant = hand.determinant();
        if (Math.abs(determinant) < 1.0e-8f) return;

        // A reflected world reverses both bases. Only the inventory reverses the hand basis alone.
        boolean inventory = determinant < 0 && inverseView.determinant() > 0;
        var up = inventory ? new Vector3f(0, -1, 0) : inverseView.getRow(1, new Vector3f());
        hand.invert().transform(up).normalize();
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, up.x, up.y, up.z));
        pose.mulPose(Axis.YP.rotationDegrees(90));
        float scale = firstPerson ? 0.58F : 0.8F;
        pose.scale(scale, scale, scale);
        pose.translate(0, (4.5F - height) / 16F, 0);
    }
}
