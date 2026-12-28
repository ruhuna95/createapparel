package com.rexhub.createapparel.client.garment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.model.HumanoidModel;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class LegEnvelopeGeometry {
    private final boolean useLegTop;
    private final boolean seated;
    private final Matrix4f right;
    private final Matrix4f left;
    private final float rightShift, leftShift;
    private final float[][] legs = new float[2][24];
    private final float[] crouchingRearSlopes = {Float.NaN, Float.NaN};
    private final Vector3f[] axes = new Vector3f[2];
    private final Vector3f[] frontNormals = new Vector3f[2];
    private float torsoBottom = Float.NaN;
    private float torsoFront;
    private float garmentMargin;

    public LegEnvelopeGeometry(HumanoidModel<?> player) {
        this(player, new HumanoidRenderPose(player));
    }

    LegEnvelopeGeometry(HumanoidModel<?> player, HumanoidRenderPose pose) {
        Matrix4f inverse = new Matrix4f(pose.local(player.body).pose());
        if (Math.abs(inverse.determinant()) < 1e-8F) inverse.identity();
        else inverse.invert();
        var rightPose = pose.local(player.rightLeg).pose();
        var leftPose = pose.local(player.leftLeg).pose();
        right = new Matrix4f(inverse).mul(rightPose);
        left = inverse.mul(leftPose);
        rightShift = hipShift(right, -1.9F);
        leftShift = hipShift(left, 1.9F);
        sample(legs[0], right);
        sample(legs[1], left);
        axes[0] = direction(right, 0, 1, 0);
        axes[1] = direction(left, 0, 1, 0);
        frontNormals[0] = direction(right, 0, 0, -1);
        frontNormals[1] = direction(left, 0, 0, -1);
        // Vanilla crouching moves both pivots together; an animation can also lower just the torso.
        boolean offsetHips = Math.abs(leftPose.m32() - rightPose.m32()) > 1e-4F
                || Math.abs(leftPose.m31() - rightPose.m31()) > 1e-4F
                || Math.abs(leftPose.m30() - 1.9F) > 1e-4F || Math.abs(rightPose.m30() + 1.9F) > 1e-4F;
        boolean raised = Math.min(right.m31(), left.m31()) < 12 - 1e-4F;
        boolean shiftedTogether = player.crouching ? leftPose.m31() < 12 - 1e-4F
                : raised || Math.abs(leftPose.m32()) > 1e-4F || Math.abs(leftPose.m31() - 12) > 1e-4F;
        boolean displacedHips = !player.riding && (offsetHips || shiftedTogether);
        seated = -axes[0].z > Math.abs(axes[0].y) && -axes[1].z > Math.abs(axes[1].y);
        useLegTop = displacedHips || seated || hasLateralRotation(right) || hasLateralRotation(left);
        if (useLegTop) {
            torsoBottom = 12;
        } else if (player.crouching && !player.riding) {
            crouchingRearSlopes[0] = rearSlope(right);
            crouchingRearSlopes[1] = rearSlope(left);
            player.body.visit(new PoseStack(), (stack, path, index, cube) -> {
                float bottom = 24 - cube.maxY;
                if (!Float.isFinite(torsoBottom) || bottom < torsoBottom) {
                    torsoBottom = bottom;
                    torsoFront = cube.minZ;
                }
            });
        }
    }

    public LegEnvelopeGeometry(HumanoidModel<?> player, ClientGarmentAssets.ResolvedGarment garment) {
        this(player);
        fitGarment(garment);
    }

    LegEnvelopeGeometry(LegEnvelopeGeometry source, ClientGarmentAssets.ResolvedGarment garment) {
        useLegTop = source.useLegTop;
        seated = source.seated;
        right = source.right;
        left = source.left;
        rightShift = source.rightShift;
        leftShift = source.leftShift;
        for (int i = 0; i < 2; i++) {
            System.arraycopy(source.legs[i], 0, legs[i], 0, legs[i].length);
            axes[i] = source.axes[i];
            frontNormals[i] = source.frontNormals[i];
            crouchingRearSlopes[i] = source.crouchingRearSlopes[i];
        }
        torsoBottom = source.torsoBottom;
        torsoFront = source.torsoFront;
        fitGarment(garment);
    }

    private void fitGarment(ClientGarmentAssets.ResolvedGarment garment) {
        for (var part : garment.parts()) {
            if (!part.semanticName().contains("leg")) continue;
            var element = part.model().elements().get(0);
            boolean right = element.from().x() + element.to().x() < 0;
            Matrix4f matrix = new Matrix4f(right ? this.right : left)
                    .translate(right ? 1.9F : -1.9F, -12, 0);
            float[] target = legs[right ? 0 : 1];
            int[] order = {0, 1, 4, 5, 3, 2, 7, 6};
            Vector3f point = new Vector3f();
            for (int i = 0; i < 8; i++) {
                var corner = FlatGarmentGeometry.rotate(element.corners().get(order[i]), element.rotation());
                float dx = Math.abs(corner.x() - (right ? -2 : 2));
                garmentMargin = Math.max(garmentMargin, Math.max(dx, Math.abs(corner.z())) - 2);
                matrix.transformPosition(point.set(corner.x(), 24 - corner.y(), corner.z()));
                target[i * 3] = point.x;
                target[i * 3 + 1] = 24 - point.y;
                target[i * 3 + 2] = point.z;
            }
        }
    }

    private static Vector3f direction(Matrix4f matrix, float x, float y, float z) {
        Vector3f result = matrix.transformDirection(new Vector3f(x, y, z));
        if (result.lengthSquared() < 1e-12F) result.set(x, y, z);
        else result.normalize();
        result.y = -result.y;
        return result;
    }

    private static boolean hasLateralRotation(Matrix4f leg) {
        // HumanoidModel gives each walking leg 0.005 radians of both yaw and roll.
        float tolerance = .01F * leg.m00();
        return leg.m01() * leg.m01() + leg.m02() * leg.m02() > tolerance * tolerance;
    }

    static final class Input {
        private final Matrix4f right = new Matrix4f(), left = new Matrix4f();
        private boolean useLegTop, seated;
        private float torsoBottom, torsoFront, rightRearSlope, leftRearSlope;

        boolean matches(LegEnvelopeGeometry legs) {
            return useLegTop == legs.useLegTop && seated == legs.seated
                    && Float.compare(torsoBottom, legs.torsoBottom) == 0
                    && Float.compare(torsoFront, legs.torsoFront) == 0
                    && right.equals(legs.right) && left.equals(legs.left)
                    && Float.compare(rightRearSlope, legs.crouchingRearSlopes[0]) == 0
                    && Float.compare(leftRearSlope, legs.crouchingRearSlopes[1]) == 0;
        }

        void set(LegEnvelopeGeometry legs) {
            right.set(legs.right);
            left.set(legs.left);
            useLegTop = legs.useLegTop;
            seated = legs.seated;
            torsoBottom = legs.torsoBottom;
            torsoFront = legs.torsoFront;
            rightRearSlope = legs.crouchingRearSlopes[0];
            leftRearSlope = legs.crouchingRearSlopes[1];
        }
    }

    float garmentMargin() { return garmentMargin; }
    boolean usesLegTop() { return useLegTop; }
    boolean seated() { return seated; }

    void legPoint(int side, float x, float along, float z, Vector3f result) {
        // Apparel centers the four-pixel leg at +/-2, while the joint is at +/-1.9.
        (side == 0 ? right : left).transformPosition(result.set(x + (side == 0 ? -.1F : .1F), along, z));
        result.y = 24 - result.y;
    }

    boolean hasBodyEdges() { return Float.isFinite(torsoBottom); }
    float torsoBottom() { return torsoBottom; }
    float torsoFront() { return torsoFront; }

    void axis(int side, Vector3f result) { result.set(axes[side]); }

    void frontEdge(int side, float across, float clearance, Vector3f result) {
        float[] box = legs[side];
        result.set(box[0] + (box[3] - box[0]) * across,
                box[1] + (box[4] - box[1]) * across,
                box[2] + (box[5] - box[2]) * across).fma(clearance, frontNormals[side]);
    }

    float crouchingRearSlope(int side) {
        return crouchingRearSlopes[side];
    }

    private static float rearSlope(Matrix4f pose) {
        Vector3f direction = pose.transformDirection(new Vector3f(0, 1, 0)).normalize();
        return direction.y > 0.000001F ? direction.z / direction.y : Float.NaN;
    }

    public static float layerClearance(GarmentSlot slot) {
        return slot == GarmentSlot.COAT ? 0.075F : slot == GarmentSlot.OUTER ? 0.05F : 0.025F;
    }

    float extensionSlope(int side, int component) {
        Vector3f axis = axes[side];
        if (axis.y >= -1e-5F) return Float.POSITIVE_INFINITY;
        float outward = switch (component) {
            case 0 -> side == 0 ? -axis.x : axis.x;
            case 1 -> -axis.z;
            default -> axis.z;
        };
        return Math.max(0, outward / -axis.y);
    }

    float hipShift(int side) {
        return side == 0 ? rightShift : leftShift;
    }

    private static float hipShift(Matrix4f transform, float restX) {
        float dx = transform.m30() - restX;
        float dz = transform.m32();
        return Math.min(1, dx * dx + dz * dz);
    }

    float sharedForwardSlope(float waistY, float waistZ, float clearance) {
        float slope = 0;
        for (int side = 0; side < 2; side++) {
            Vector3f axis = axes[side];
            if (axis.z >= 0 || -axis.z <= Math.abs(axis.y)) return 0;
            float forward = -axis.z - Math.abs(axis.y);
            float[] box = legs[side];
            for (int i = 0; i < box.length; i += 3) {
                float depth = waistY - box[i + 1];
                if (depth > 0) forward = Math.min(forward, (waistZ - box[i + 2] - clearance) / depth);
            }
            if (forward <= 0) return 0;
            slope = side == 0 ? forward : Math.min(slope, forward);
        }
        return -slope;
    }

    private static void sample(float[] target, Matrix4f matrix) {
        Vector3f point = new Vector3f();
        for (int i = 0; i < 8; i++) {
            matrix.transformPosition(point.set((i & 1) == 0 ? -2 : 2,
                    (i & 2) == 0 ? 0 : 12, (i & 4) == 0 ? -2 : 2));
            target[i * 3] = point.x;
            target[i * 3 + 1] = 24 - point.y;
            target[i * 3 + 2] = point.z;
        }
    }

    public boolean extents(int side, float bottom, float top, float[] result) {
        result[0] = result[2] = Float.POSITIVE_INFINITY;
        result[1] = result[3] = Float.NEGATIVE_INFINITY;
        float[] box = legs[side];
        for (int i = 0; i < 8; i++) {
            int a = i * 3;
            if (box[a + 1] >= bottom && box[a + 1] <= top) include(result, box[a], box[a + 2]);
            for (int bit = 1; bit <= 4; bit *= 2) {
                if ((i & bit) != 0) continue;
                int b = (i | bit) * 3;
                intersect(box, a, b, bottom, result);
                intersect(box, a, b, top, result);
            }
        }
        return Float.isFinite(result[0]);
    }

    float lateralSlope(int side, float waistX, float waistY, float front, float back, float clearance) {
        float slope = 0;
        float[] box = legs[side];
        for (int i = 0; i < 8; i++) {
            int index = i * 3;
            float depth = waistY - box[index + 1];
            if (depth <= 0) continue;
            float reach = Math.max(0, Math.max(front - box[index + 2], box[index + 2] - back));
            float protrusion = side == 0 ? waistX - box[index] + clearance : box[index] + clearance - waistX;
            slope = Math.max(slope, protrusion / (float) Math.hypot(depth, reach));
        }
        return slope;
    }

    private static void intersect(float[] box, int a, int b, float y, float[] result) {
        float dy = box[b + 1] - box[a + 1];
        if (Math.abs(dy) < 0.000001F) return;
        float t = (y - box[a + 1]) / dy;
        if (t >= 0 && t <= 1) include(result,
                box[a] + t * (box[b] - box[a]), box[a + 2] + t * (box[b + 2] - box[a + 2]));
    }

    private static void include(float[] result, float x, float z) {
        result[0] = Math.min(result[0], x);
        result[1] = Math.max(result[1], x);
        result[2] = Math.min(result[2], z);
        result[3] = Math.max(result[3], z);
    }
}
