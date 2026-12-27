package com.rexhub.createapparel.release;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.gametest.RetailSetupGameTests;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.GameTestTicker;
import net.minecraft.gametest.framework.MultipleTestTracker;
import net.minecraft.gametest.framework.StructureUtils;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.world.level.block.Rotation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("apparel_release_tests")
public final class ReleaseMixinTestMod {
    private final GameTestTicker ticker = new GameTestTicker();
    private MultipleTestTracker tracker;
    private int elapsedTicks;

    public ReleaseMixinTestMod() {
        var migration = System.getProperty("apparel.releaseMigration");
        if (migration != null) {
            MinecraftForge.EVENT_BUS.addListener(new ReleaseMigration(migration)::tick);
            return;
        }
        MinecraftForge.EVENT_BUS.addListener(this::started);
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void started(ServerStartedEvent event) {
        var tests = java.util.Arrays.stream(RetailSetupGameTests.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(GameTest.class)).map(method -> {
                    var test = method.getAnnotation(GameTest.class);
                    return new TestFunction(test.batch(), method.getName().toLowerCase(java.util.Locale.ROOT),
                            "apparel_release_tests:release_retail", StructureUtils.getRotationForRotationSteps(test.rotationSteps()),
                            test.timeoutTicks(), test.setupTicks(), test.required(), test.requiredSuccesses(), test.attempts(), helper -> {
                                try {
                                    method.invoke(null, helper);
                                } catch (ReflectiveOperationException exception) {
                                    if (exception.getCause() instanceof RuntimeException cause) throw cause;
                                    throw new IllegalStateException(exception);
                                }
                            });
                }).toList();
        if (tests.size() != 4) throw new IllegalStateException("Expected commerce tests: " + tests.size());
        tracker = new MultipleTestTracker(GameTestRunner.runTests(tests, new BlockPos(0, 80, 0),
                Rotation.NONE, event.getServer().overworld(), ticker, 4));
    }

    private void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || tracker == null) return;
        ticker.tick();
        if (tracker.isDone() || ++elapsedTicks > 1200) {
            if (tracker.isDone() && !tracker.hasFailedRequired() && !tracker.hasFailedOptional()) {
                LogUtils.getLogger().info("RELEASE_RETAIL_TESTS_PASSED {}", tracker.getTotalCount());
            } else {
                LogUtils.getLogger().error("RELEASE_RETAIL_TESTS_FAILED {} {}", tracker, tracker.getFailedRequired());
            }
            tracker = null;
            event.getServer().halt(false);
        }
    }
}
