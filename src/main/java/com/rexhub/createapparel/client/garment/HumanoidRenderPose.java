package com.rexhub.createapparel.client.garment;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

public final class HumanoidRenderPose {
    private final HumanoidModel<?> model;
    PoseStack.Pose upperBody;
    PartBend torsoBend, leftArmBend, rightArmBend, leftLegBend, rightLegBend;
    private PoseStack scratch;
    private LegEnvelopeGeometry legs;
    private PoseStack.Pose body, head, leftArm, rightArm, leftLeg, rightLeg;

    public HumanoidRenderPose(HumanoidModel<?> model) {
        this.model = model;
    }

    HumanoidModel<?> model() {
        return model;
    }

    @javax.annotation.Nullable
    public PartBend bend(ModelPart part) {
        if (part == model.body) return torsoBend;
        if (part == model.leftArm) return leftArmBend;
        if (part == model.rightArm) return rightArmBend;
        if (part == model.leftLeg) return leftLegBend;
        if (part == model.rightLeg) return rightLegBend;
        return null;
    }

    LegEnvelopeGeometry legs() {
        if (legs == null) legs = new LegEnvelopeGeometry(model, this);
        return legs;
    }

    public PoseStack.Pose local(ModelPart part) {
        if (part == model.body) return body == null ? body = capture(part) : body;
        if (part == model.head) return head == null ? head = capture(part) : head;
        if (part == model.leftArm) return leftArm == null ? leftArm = capture(part) : leftArm;
        if (part == model.rightArm) return rightArm == null ? rightArm = capture(part) : rightArm;
        if (part == model.leftLeg) return leftLeg == null ? leftLeg = capture(part) : leftLeg;
        if (part == model.rightLeg) return rightLeg == null ? rightLeg = capture(part) : rightLeg;
        throw new IllegalArgumentException("Part does not belong to the current humanoid");
    }

    private PoseStack.Pose capture(ModelPart part) {
        if (scratch == null) scratch = new PoseStack();
        scratch.pushPose();
        if (upperBody != null && (part == model.head || part == model.leftArm || part == model.rightArm)) {
            scratch.last().pose().mul(upperBody.pose());
            scratch.last().normal().mul(upperBody.normal());
        }
        part.translateAndRotate(scratch);
        var pose = scratch.last();
        scratch.popPose();
        // Vanilla translates in blocks. Garment vertices and joint offsets are in model pixels.
        var matrix = pose.pose();
        matrix.setTranslation(matrix.m30() * 16, matrix.m31() * 16, matrix.m32() * 16);
        if (!pose.normal().isFinite()) pose.normal().identity();
        return pose;
    }
}
