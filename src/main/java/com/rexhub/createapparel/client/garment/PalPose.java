package com.rexhub.createapparel.client.garment;

import com.rexhub.createapparel.client.mixin.ModelPartAccessor;
import com.zigythebird.playeranim.accessors.IMutableModel;
import net.minecraft.client.model.geom.ModelPart;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

public final class PalPose {
    private static final MethodHandle CUBE_BEND = findBend();

    private PalPose() {}

    private static MethodHandle findBend() {
        if (!net.neoforged.fml.ModList.get().isLoaded("bendable_cuboids")) return null;
        try {
            var api = Class.forName("com.zigythebird.bendable_cuboids.api.BendableCube");
            return MethodHandles.publicLookup().unreflect(api.getMethod("getBend"));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            com.mojang.logging.LogUtils.getLogger().warn("Bendable Cuboids API unavailable", unavailable);
            return null;
        }
    }

    public static boolean capture(HumanoidRenderPose pose) {
        // PAL can publish bend values even while the skin is rendered as a rigid cuboid.
        if (CUBE_BEND == null) return false;
        var model = pose.model();
        if (!(model instanceof IMutableModel animated) || animated.playerAnimLib$getAnimation() == null) return false;
        pose.torsoBend = read(model.body, false);
        pose.leftArmBend = read(model.leftArm, true);
        pose.rightArmBend = read(model.rightArm, true);
        pose.leftLegBend = read(model.leftLeg, true);
        pose.rightLegBend = read(model.rightLeg, true);
        return pose.torsoBend != null || pose.leftArmBend != null || pose.rightArmBend != null
                || pose.leftLegBend != null || pose.rightLegBend != null;
    }

    private static PartBend read(ModelPart part, boolean limb) {
        if (part.isEmpty()) return null;
        var cube = ((ModelPartAccessor) (Object) part).createapparel$cubes().getFirst();
        if (!CUBE_BEND.type().parameterType(0).isInstance(cube)) return null;
        float angle;
        try {
            angle = (float) CUBE_BEND.invoke(cube);
        } catch (Throwable unavailable) {
            return null;
        }
        if (!Float.isFinite(angle) || Math.abs(angle) < .0001F) return null;
        return new PartBend((cube.minX + cube.maxX) * .5F, (cube.minY + cube.maxY) * .5F,
                (cube.minZ + cube.maxZ) * .5F, cube.maxY - cube.minY, limb, 0, angle);
    }
}
