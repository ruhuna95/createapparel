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
                        if (view == 0) matrix.set(new Matrix3f(camera).invert());
                        if (view == 2) matrix.scale(30, 30, -30).rotateZ((float) Math.PI);
                        matrix.translate(hand * 0.35F, 1.1F, -0.6F).rotateXYZ(-1.3F, hand * 2.2F, 0.4F).scale(1.1F, 0.9F, 1);
                        var grip = matrix.getTranslation(new Vector3f());
                        var down = view == 2 ? new Vector3f(0, 1, 0) : camera.transform(new Vector3f(0, -1, 0));
                        ShoppingBagPose.hang(pose, height, view == 0);
                        var model = new Matrix4f(pose.last().pose()).translate(-0.5F, -0.5F, -0.5F);
                        var handle = model.transformPosition(new Vector3f(0.5F, (height + 3.5F) / 16, 0.5F));
                        var base = model.transformPosition(new Vector3f(0.5F, 0, 0.5F));
                        assertTrue(handle.distance(grip) < 0.0001F);
                        var gravity = base.sub(handle).normalize();
                        if (view != 2) camera.transform(gravity);
                        assertTrue(gravity.distance(down) < 0.0001F);
                    }
    }

    @Test
    void cameraYawCannotTurnVerticalBobbingIntoLateralMotion() {
        for (float yaw : new float[]{0, 1.57F, 3.14F, 4.7F}) {
            for (int hand : new int[]{-1, 1}) {
                var camera = new Matrix3f().rotateX(0.4F).rotateY(yaw);
                var baseline = new Vector3f();
                for (float bob : new float[]{0, -0.06F, 0.03F}) {
                    var pose = new PoseStack();
                    pose.last().pose().set(new Matrix3f(camera).invert())
                            .translate(hand * 0.4F, bob, -0.65F).rotateY(hand * 0.7F);
                    ShoppingBagPose.hang(pose, 10, true);
                    var bottom = camera.transform(pose.last().pose().transformPosition(new Vector3f(0, -0.5F, 0)));
                    if (bob == 0) baseline.set(bottom);
                    assertTrue(bottom.sub(baseline).distance(0, bob, 0) < 0.0001F);
                    var up = camera.transform(pose.last().pose().transformDirection(new Vector3f(0, 1, 0))).normalize();
                    assertTrue(up.distance(camera.transform(new Vector3f(0, 1, 0))) < 0.0001F);
                }
            }
        }
    }

    @Test
    void sideFacesForwardInHand() {
        var pose = new PoseStack();
        ShoppingBagPose.hang(pose, 10, true);
        var side = pose.last().pose().transformDirection(new Vector3f(1, 0, 0)).normalize();
        assertTrue(side.distance(new Vector3f(0, 0, -1)) < 0.0001F);
    }
}
