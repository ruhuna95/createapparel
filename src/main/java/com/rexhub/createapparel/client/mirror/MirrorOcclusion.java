package com.rexhub.createapparel.client.mirror;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

import java.util.function.Predicate;

final class MirrorOcclusion {
    private static final double MARGIN = 0.01;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final Matrix4f previousView = new Matrix4f();
    private final Matrix4f previousProjection = new Matrix4f();
    private Vec3 previousEye = Vec3.ZERO;
    private long lastFrame = -1;
    private long chunks;
    private int remaining;
    private int width, height;

    boolean begin(long frame, Vec3 eye, Matrix4f view, Matrix4f projection, long revision, boolean changed,
                  int width, int height) {
        boolean stationary = !changed && width == this.width && height == this.height && chunks == revision && lastFrame == frame - 1 && previousEye.equals(eye)
                && previousView.equals(view) && previousProjection.equals(projection);
        previousEye = eye;
        previousView.set(view);
        previousProjection.set(projection);
        chunks = revision;
        lastFrame = frame;
        this.width = width;
        this.height = height;
        remaining = 2048;
        return stationary;
    }

    boolean covered(ClientLevel level, AABB bounds) {
        if (remaining <= 0 || !GL.getCapabilities().OpenGL33) return false;
        return covered(previousEye, bounds, pos -> {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return false;
            var state = chunk.getBlockState(pos);
            return state.getRenderShape() == RenderShape.MODEL && state.isSolidRender(level, pos)
                    && state.isCollisionShapeFullBlock(level, pos);
        });
    }

    boolean covered(Vec3 eye, AABB bounds, Predicate<BlockPos> opaque) {
        double x = gap(eye.x, bounds.minX, bounds.maxX);
        double y = gap(eye.y, bounds.minY, bounds.maxY);
        double z = gap(eye.z, bounds.minZ, bounds.maxZ);
        Axis axis = x > y && x > z ? Axis.X : y > z ? Axis.Y : Axis.Z;
        Axis u = axis == Axis.X ? Axis.Z : Axis.X;
        Axis v = axis == Axis.Y ? Axis.Z : Axis.Y;
        double start = eye.get(axis);
        double near = start < bounds.min(axis) ? bounds.min(axis) : bounds.max(axis);
        double far = start < bounds.min(axis) ? bounds.max(axis) : bounds.min(axis);
        if (!(Math.max(x, Math.max(y, z)) > 1.5)) return false;
        int sign = start < near ? 1 : -1;
        int first = Mth.floor(near - sign * .5);
        // The entire ray bundle must cross a solid slice. Bound both depths of the box, including its silhouette.
        for (int i = 0; i < 64 && remaining > 0; i++) {
            int block = first - sign * i;
            double depth = block + .5 - start;
            if (depth * sign < 1) break;
            double a = depth / (near - start), b = depth / (far - start);
            if (!(a < 1 && b > 0)) continue;
            int left = low(eye.get(u), bounds.min(u), a, b);
            int right = high(eye.get(u), bounds.max(u), a, b);
            int bottom = low(eye.get(v), bounds.min(v), a, b);
            int top = high(eye.get(v), bounds.max(v), a, b);
            if (solidSlice(axis, block, left, right, bottom, top, opaque)) return true;
        }
        return false;
    }

    private static double gap(double origin, double lo, double hi) {
        return Math.max(lo - origin, origin - hi);
    }

    private static int low(double origin, double edge, double a, double b) {
        return Mth.floor(origin + Math.min((edge - origin) * a, (edge - origin) * b) - MARGIN);
    }

    private static int high(double origin, double edge, double a, double b) {
        return Mth.floor(origin + Math.max((edge - origin) * a, (edge - origin) * b) + MARGIN);
    }

    private boolean solidSlice(Axis axis, int block, int left, int right, int bottom, int top, Predicate<BlockPos> opaque) {
        for (int i = left; i <= right; i++) {
            for (int j = bottom; j <= top; j++) {
                if (remaining-- <= 0) return false;
                switch (axis) {
                    case X -> cursor.set(block, j, i);
                    case Y -> cursor.set(i, block, j);
                    case Z -> cursor.set(i, j, block);
                }
                if (!opaque.test(cursor)) return false;
            }
        }
        return true;
    }

    static final class Samples {
        private int query;
        private long submitted = -1;
        private long requested = -1;

        boolean check(long frame) {
            if (query != 0 && GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return false;
            requested = frame;
            return query != 0 && submitted == frame - 1 && GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT) == 0;
        }

        boolean begin(long frame) {
            if (requested != frame) return false;
            if (GL15.glGetQueryi(GL33.GL_ANY_SAMPLES_PASSED, GL15.GL_CURRENT_QUERY) != 0) return false;
            if (query == 0) query = GL15.glGenQueries();
            GL15.glBeginQuery(GL33.GL_ANY_SAMPLES_PASSED, query);
            submitted = frame;
            return true;
        }

        void end() {
            GL15.glEndQuery(GL33.GL_ANY_SAMPLES_PASSED);
        }

        void close() {
            if (query != 0) GL15.glDeleteQueries(query);
            query = 0;
        }
    }
}
