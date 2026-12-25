package com.rexhub.createapparel.client.model;

import com.rexhub.createapparel.commerce.ShoppingVisual;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.rexhub.createapparel.entity.Citizen;
import net.minecraft.world.entity.HumanoidArm;
import com.rexhub.createapparel.entity.CitizenAge;
import com.rexhub.createapparel.entity.CitizenBehaviorMode;
import com.rexhub.createapparel.entity.PosePreset;
import com.rexhub.createapparel.entity.CitizenLookMode;
import net.minecraft.util.Mth;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;

public final class CitizenModel extends HumanoidModel<Citizen> {
    public static final float BODY_SCALE = 0.9375F;

    private float mealLift;

    public CitizenModel(ModelPart root) { super(root); }

    public static LayerDefinition createBodyLayer() {
        var mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0);
        mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-4, -8, -4, 8, 8, 8), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("hat", CubeListBuilder.create().texOffs(0, 16)
                .addBox(-4, -8, -4, 8, 8, 8, new CubeDeformation(0.25F)), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32);
    }

    public void apply(Citizen entity, float partialTick) {
        mealLift = 0;
        applyAge(entity.citizenState().age());
        head.setPos(0, 0, 0);
        double time = entity.level().getGameTime() + partialTick;
        double phase = entity.getId() * 2.399963229728653;
        head.yRot = (float) (Math.sin(time / 94 + phase) * Math.toRadians(12));
        head.xRot = (float) (Math.sin(time / 137 + phase * 1.7) * Math.toRadians(5));
        head.zRot = 0;
        hat.copyFrom(head);
        body.setRotation(0, 0, 0);
        rightArm.setRotation(0, 0, 0);
        leftArm.setRotation(0, 0, 0);
        rightLeg.setRotation(0, 0, 0);
        leftLeg.setRotation(0, 0, 0);
        boolean slim = entity.citizenState().appearance().armProfile() == com.rexhub.createapparel.apparel.ArmProfile.SLIM;
        rightArm.y = leftArm.y = slim ? 2.5F : 2;
        var behavior = entity.citizenState().behavior();
        if (behavior.mode() == CitizenBehaviorMode.POSE) {
            applyPose(behavior.pose());
        } else if (behavior.mode() == CitizenBehaviorMode.STAND && behavior.lookMode() != CitizenLookMode.IDLE && entity.walkAnimation.speed(partialTick) < 0.01F) {
            head.yRot = Mth.wrapDegrees(Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot)
                    - Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot)) * Mth.DEG_TO_RAD;
            head.xRot = Mth.lerp(partialTick, entity.xRotO, entity.getXRot()) * Mth.DEG_TO_RAD;
            hat.copyFrom(head);
        } else if (behavior.mode().moves() || entity.walkAnimation.speed(partialTick) >= 0.01F) {
            float swing = walkCyclePosition(entity.citizenState().age(), entity.walkAnimation.position(partialTick));
            float amount = entity.walkAnimation.speed(partialTick);
            rightArm.xRot = net.minecraft.util.Mth.cos(swing * 0.6662F + (float) Math.PI) * amount;
            leftArm.xRot = net.minecraft.util.Mth.cos(swing * 0.6662F) * amount;
            rightLeg.xRot = net.minecraft.util.Mth.cos(swing * 0.6662F) * 1.4F * amount;
            leftLeg.xRot = net.minecraft.util.Mth.cos(swing * 0.6662F + (float) Math.PI) * 1.4F * amount;
        }
        var visual = entity.shoppingVisual();
        if (!visual.item().isEmpty()) {
            applyShoppingPose(visual.motion(), entity.getMainArm(),
                    (float) (visual.end() - entity.level().getGameTime()) - partialTick);
        }
    }

    public void applyShoppingPose(ShoppingVisual.Motion motion, HumanoidArm side, float remaining) {
        boolean right = side == HumanoidArm.RIGHT;
        ModelPart arm = right ? rightArm : leftArm;
        float sign = right ? 1 : -1;
        arm.xRot = arm.xRot * .5F - Mth.PI / 10;
        if (motion == ShoppingVisual.Motion.CARRY) return;
        if (motion == ShoppingVisual.Motion.HANDOFF) {
            float reach = Mth.sin(Mth.PI * Mth.clamp(remaining / ShoppingVisual.HANDOFF_TICKS, 0, 1));
            arm.xRot -= 1.2F * reach;
            arm.yRot = -.18F * sign * reach;
            return;
        }
        boolean drink = motion == ShoppingVisual.Motion.DRINK;
        float fraction = Mth.clamp(remaining / ShoppingVisual.MEAL_TICKS, 0, 1);
        float lift = (1 - (float) Math.pow(fraction, 27)) * Mth.clamp(remaining / 4, 0, 1);
        mealLift = lift;
        float bob = fraction < .8F ? Mth.abs(Mth.cos(remaining * Mth.PI / 4)) : 0;
        head.yRot *= 1 - lift;
        head.xRot = Mth.lerp(lift, head.xRot, drink ? -.28F - bob * .05F : .16F + bob * .09F);
        hat.copyFrom(head);
        arm.xRot = Mth.lerp(lift, arm.xRot, drink ? -1.70F - bob * .04F : -1.54F - bob * .08F);
        arm.yRot = -.55F * sign * lift;
    }

    public void positionMeal(PoseStack pose, HumanoidArm side, ShoppingVisual.Motion motion) {
        if (mealLift <= 0) return;
        boolean drink = motion == ShoppingVisual.Motion.DRINK;
        float yaw = side == HumanoidArm.RIGHT ? rightArm.yRot : leftArm.yRot;
        pose.mulPose(Axis.YP.rotation(yaw));
        pose.mulPose(Axis.XP.rotation(mealLift * (drink ? 1.25F : .48F)));
        if (drink) {
            // Roll the flat bottle about its neck, keeping the generated item's display offset centered.
            pose.translate(0, -1.5F * mealLift / 16, (1 - mealLift) / 16);
            pose.mulPose(Axis.YP.rotationDegrees((side == HumanoidArm.RIGHT ? 65 : -65) * mealLift));
            pose.translate(0, 0, -1 / 16F);
        }
    }

    public static float walkCyclePosition(CitizenAge age, float position) {
        return position * (age == CitizenAge.CHILD ? 1.5F : 1);
    }

    public void applyPose(PosePreset preset) {
        var pose = preset.rotations();
        HumanoidPose.rotate(head, pose.head());
        HumanoidPose.rotate(body, pose.body());
        HumanoidPose.rotate(leftArm, pose.leftArm());
        HumanoidPose.rotate(rightArm, pose.rightArm());
        HumanoidPose.rotate(leftLeg, pose.leftLeg());
        HumanoidPose.rotate(rightLeg, pose.rightLeg());
        hat.copyFrom(head);
    }

    public void applyAge(CitizenAge age) {
        head.xScale = head.yScale = head.zScale = age.headScale() / age.scale();
        hat.copyFrom(head);
    }
}
