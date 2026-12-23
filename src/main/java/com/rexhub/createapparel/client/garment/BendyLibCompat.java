package com.rexhub.createapparel.client.garment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Direction;
import net.minecraft.util.Tuple;
import net.minecraftforge.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Optional;

public final class BendyLibCompat {
    private static final Api API = load();

    private BendyLibCompat() {}

    private static Api load() {
        if (!ModList.get().isLoaded("bendylib") || !ModList.get().isLoaded("playeranimator")) return null;
        try {
            return new Api();
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Unavailable playerAnimator bend API", e);
            return null;
        }
    }

    public static boolean configureLayer(Object layer) {
        if (API == null) return false;
        try {
            if (!(boolean) API.enabled.invoke()) return false;
            API.setUpper.invoke(layer, false);
            return true;
        } catch (Throwable e) {
            LogUtils.getLogger().warn("Could not configure apparel as a full-body layer", e);
            return false;
        }
    }

    public static void capture(AbstractClientPlayer player, HumanoidRenderPose pose) {
        if (API == null || API.failed) return;
        try {
            Object animation = API.animation.invoke(player);
            if (!(boolean) API.active.invoke(animation)) return;
            Object body = API.bend.invoke(animation, "body");
            if (((Number) API.angle.invoke(body)).floatValue() != 0) {
                var stack = new PoseStack();
                API.rotate.invoke(stack, body);
                pose.upperBody = stack.last();
            }
            var model = pose.model();
            pose.torsoBend = API.read(model.body);
            pose.leftArmBend = API.read(model.leftArm);
            pose.rightArmBend = API.read(model.rightArm);
            pose.leftLegBend = API.read(model.leftLeg);
            pose.rightLegBend = API.read(model.rightLeg);
        } catch (Throwable e) {
            API.failed = true;
            LogUtils.getLogger().warn("Disabling incompatible bendy-lib apparel integration", e);
        }
    }

    private static MethodHandle method(String type, String name, Class<?>... arguments) throws ReflectiveOperationException {
        return MethodHandles.publicLookup().unreflect(Class.forName(type).getMethod(name, arguments));
    }

    private static final class Api {
        private static final String ANIM = "dev.kosmx.playerAnim.";
        private static final String LIB = "io.github.kosmx.bendylib.";
        private static final String CUBE = LIB + "impl.BendableCuboid";
        private final MethodHandle enabled = method(ANIM + "impl.Helper", "isBendEnabled");
        private final MethodHandle setUpper = method(ANIM + "impl.IUpperPartHelper", "setUpperPart", boolean.class);
        private final MethodHandle animation = method(ANIM + "impl.IAnimatedPlayer", "playerAnimator_getAnimation");
        private final MethodHandle active = method(ANIM + "core.impl.AnimationProcessor", "isActive");
        private final MethodHandle bend = method(ANIM + "core.impl.AnimationProcessor", "getBend", String.class);
        private final MethodHandle angle = method(ANIM + "core.util.Pair", "getRight");
        private final MethodHandle rotate = method(ANIM + "impl.animation.IBendHelper", "rotateMatrixStack",
                PoseStack.class, Class.forName(ANIM + "core.util.Pair"));
        private final MethodHandle cube = method(LIB + "ModelPartAccessor", "optionalGetCuboid", ModelPart.class, int.class);
        private final MethodHandle mutator = method(LIB + "MutableCuboid", "getActiveMutator");
        private final Class<?> type = Class.forName(CUBE);
        private final MethodHandle amount = method(CUBE, "getBend");
        private final MethodHandle axis = method(CUBE, "getBendAxis");
        private final MethodHandle direction = method(CUBE, "getBendDirection");
        private final MethodHandle x = method(CUBE, "getBendX");
        private final MethodHandle y = method(CUBE, "getBendY");
        private final MethodHandle z = method(CUBE, "getBendZ");
        private final MethodHandle height = method(CUBE, "bendHeight");
        private boolean failed;

        private Api() throws ReflectiveOperationException {}

        private PartBend read(ModelPart part) throws Throwable {
            var source = (Optional<?>) cube.invoke(part, 0);
            if (source.isEmpty()) return null;
            var current = (Tuple<?, ?>) mutator.invoke(source.get());
            if (current == null || !"bend".equals(current.getA()) || !type.isInstance(current.getB())) return null;
            Object shape = current.getB();
            float radians = (float) amount.invoke(shape);
            if (!Float.isFinite(radians) || Math.abs(radians) < 1e-6F) return null;
            float azimuth = (float) axis.invoke(shape);
            float size = (float) height.invoke(shape);
            if (!Float.isFinite(azimuth) || !Float.isFinite(size) || Math.abs(size) < 1e-6F) return null;
            return new PartBend((float) x.invoke(shape), (float) y.invoke(shape), (float) z.invoke(shape), size,
                    (Direction) direction.invoke(shape) == Direction.UP, azimuth, radians);
        }
    }
}
