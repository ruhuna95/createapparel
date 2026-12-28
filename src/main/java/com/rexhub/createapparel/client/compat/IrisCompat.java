package com.rexhub.createapparel.client.compat;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModList;

import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BooleanSupplier;

public final class IrisCompat {
    private static final BooleanSupplier ACTIVE = bind();

    private IrisCompat() {}

    private static BooleanSupplier bind() {
        if (!ModList.get().isLoaded("iris")) return () -> false;
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            var active = MethodHandles.publicLookup()
                    .findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class))
                    .bindTo(instance);
            return MethodHandleProxies.asInterfaceInstance(BooleanSupplier.class, active);
        } catch (ReflectiveOperationException | LinkageError error) {
            LogUtils.getLogger().warn("Cannot query Iris. Using shader-compatible rendering.", error);
            return () -> true;
        }
    }

    public static boolean shadersActive() {
        return ACTIVE.getAsBoolean();
    }
}
