package com.rexhub.createapparel.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ShoppingBagPoseTest {
    @Test
    void gripStaysAtHandAndBottomPointsDown() {
        for (float pitch : new float[] {-1.4F, -0.5F, 0, 0.9F, 1.5F})
            for (int hand : new int[] {-1, 1})
                for (int height : new int[] {8, 10, 12})
                    for (int view = 0; view < 5; view++) {
                        var camera = new Matrix3f().rotateX(pitch).rotateY(2.1F);
                        var pose = new PoseStack();
                        var matrix = pose.last().pose();
                        if (view == 3) camera.scale(1, 1, -1);
                        if (view == 4) camera.scale(1, -1, 1);
                        if (view == 1 || view >= 3) matrix.set(camera);
                        if (view == 2) matrix.scale(30, 30, -30).rotateZ((float) Math.PI);
                        matrix.translate(hand * 0.35F, 1.1F, -0.6F).rotateXYZ(-1.3F, hand * 2.2F, 0.4F).scale(1.1F, 0.9F, 1);
                        var grip = matrix.getTranslation(new Vector3f());
                        var down = view == 2 ? new Vector3f(0, 1, 0) : camera.transform(new Vector3f(0, -1, 0));
                        ShoppingBagPose.hang(pose, camera.invert(), height, view == 0);
                        var model = new Matrix4f(pose.last().pose()).translate(-0.5F, -0.5F, -0.5F);
                        var handle = model.transformPosition(new Vector3f(0.5F, (height + 3.5F) / 16, 0.5F));
                        var base = model.transformPosition(new Vector3f(0.5F, 0, 0.5F));
                        assertTrue(handle.distance(grip) < 0.0001F);
                        assertTrue(base.sub(handle).normalize().distance(down) < 0.0001F);
                    }
    }

    @Test
    void sideFacesForwardInHand() {
        var pose = new PoseStack();
        ShoppingBagPose.hang(pose, new Matrix3f(), 10, true);
        var side = pose.last().pose().transformDirection(new Vector3f(1, 0, 0)).normalize();
        assertTrue(side.distance(new Vector3f(0, 0, -1)) < 0.0001F);
    }
}
