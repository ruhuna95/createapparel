package com.rexhub.createapparel.client.mirror;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MirrorOcclusionTest {
    private final MirrorOcclusion visibility = new MirrorOcclusion();
    private final Vec3 eye = new Vec3(.5, .5, .5);

    private void begin(long frame) {
        visibility.begin(frame, eye, new Matrix4f(), new Matrix4f(), 0, false, 1280, 720);
    }

    @Test void requireConsecutiveFramesOfTheSameCameraAndWorld() {
        var m = new Matrix4f();
        assertFalse(visibility.begin(1, eye, m, m, 0, false, 1280, 720));
        assertTrue(visibility.begin(2, eye, m, m, 0, false, 1280, 720));
        assertFalse(visibility.begin(3, eye.add(1e-6,0,0), m, m, 0, false, 1280, 720));
        assertFalse(visibility.begin(4, eye, m, m, 0, false, 1280, 720));
        assertFalse(visibility.begin(5, eye, m, m, 1, false, 1280, 720));
        assertFalse(visibility.begin(6, eye, m, m, 1, true, 1280, 720));
        assertFalse(visibility.begin(8, eye, m, m, 1, false, 1280, 720));
        assertFalse(visibility.begin(9, eye, m, m, 1, false, 1920, 1080));
        assertFalse(visibility.begin(10, eye, m, new Matrix4f().scale(2), 1, false, 1920, 1080));
    }

    @Test void completeSliceMustCoverAllPerspectiveRays() {
        begin(1);
        var panel = new AABB(-2, -2, 8, 3, 3, 8.001);
        assertTrue(visibility.covered(eye, panel, p -> p.getZ() == 6));
        assertFalse(visibility.covered(eye, panel, p -> p.getZ() == 6 && (p.getX() != 1 || p.getY() != 1)));
        assertFalse(visibility.covered(eye, panel, p -> p.getZ() >= 8 || p.getZ() < 1));
        assertFalse(visibility.covered(eye, panel, p -> p.getZ() == 6 && p.getX() < 2));
        assertTrue(visibility.covered(eye, panel, p -> p.getZ() == 6));
    }

    @Test void farEdgeAndOtherAxesAreConservative() {
        begin(1);
        var edge = new AABB(5, 0, 8, 6, 1, 16);
        assertFalse(visibility.covered(eye, edge, p -> p.getZ() == 6 && p.getX() >= 4));
        assertTrue(visibility.covered(eye, edge, p -> p.getZ() == 6 && p.getX() >= 2));
        assertTrue(visibility.covered(eye, new AABB(-9,-2,-2,-8,3,3), p -> p.getX() == -4));
        assertTrue(visibility.covered(eye, new AABB(-2,7,-2,3,8,3), p -> p.getY() == 4));
        assertFalse(visibility.covered(eye, new AABB(-1,-1,-1,2,2,2), p -> true));
    }

    @Test void workExhaustionCannotConfirmCoverage() {
        begin(1);
        assertFalse(visibility.covered(eye, new AABB(-256,-256,63,256,256,64), p -> true));
        assertFalse(visibility.covered(eye, new AABB(0,0,4,1,1,5), p -> true));
        begin(2);
        assertTrue(visibility.covered(eye, new AABB(0,0,4,1,1,5), p -> true));
    }

    @Test void noResultWithoutAnImmediatelyPrecedingDraw() {
        var samples = new MirrorOcclusion.Samples();
        assertFalse(samples.check(1));
        assertFalse(samples.check(2));
        samples.close();
        assertFalse(samples.check(5));
    }
}
