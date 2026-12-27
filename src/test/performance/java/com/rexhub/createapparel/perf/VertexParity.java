package com.rexhub.createapparel.perf;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

public final class VertexParity implements VertexConsumer {
    private static long checks, bent, packed;
    private static final BufferBuilder BEFORE = new BufferBuilder(4096);
    private static final BufferBuilder AFTER = new BufferBuilder(4096);

    public static BufferBuilder start(boolean original) {
        var builder = original ? BEFORE : AFTER;
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        return builder;
    }

    public static void compare() {
        var before = BEFORE.end();
        var after = AFTER.end();
        try {
            var a = before.vertexBuffer();
            var b = after.vertexBuffer();
            if (a.remaining() != b.remaining()) throw new AssertionError("Packed size changed");
            int stride = DefaultVertexFormat.NEW_ENTITY.getVertexSize();
            for (int i = 0; i < a.remaining(); i++) {
                if (i % stride != stride - 1 && a.get(i) != b.get(i))
                    throw new AssertionError("Packed attribute mismatch at byte " + i + " of " + stride);
            }
            Trace.view("packedVertices", a.remaining() / stride);
            if (Long.bitCount(++packed) == 1) LogUtils.getLogger().info("PACKED_PARITY parts={}", packed);
        } finally {
            before.release();
            after.release();
        }
    }
    private final long[] expected;
    private int length, cursor;
    private VertexConsumer target;

    public VertexParity(int faces) {
        expected = new long[faces * 4 * 12];
    }

    public void replay(VertexConsumer vertices) {
        target = vertices;
    }

    public void finish(boolean bend) {
        if (cursor != length) throw new AssertionError("Flexible vertex count changed");
        Trace.add("comparedVertices", length / 12);
        if (bend) bent++;
        checks++;
        if (Long.bitCount(checks) == 1 || bend && Long.bitCount(bent) == 1)
            LogUtils.getLogger().info("FLEX_VERTEX_PARITY parts={} bent={}", checks, bent);
    }

    private void check(long value) {
        if (target == null) expected[length++] = value;
        else if (cursor == length || expected[cursor++] != value)
            throw new AssertionError("Flexible vertex mismatch at attribute " + (cursor - 1));
    }

    @Override public VertexConsumer vertex(double x, double y, double z) {
        check(Double.doubleToRawLongBits(x));
        check(Double.doubleToRawLongBits(y));
        check(Double.doubleToRawLongBits(z));
        if (target != null) target.vertex(x, y, z);
        return this;
    }

    @Override public VertexConsumer color(int r, int g, int b, int a) {
        check(r << 24 | g << 16 | b << 8 | a);
        if (target != null) target.color(r, g, b, a);
        return this;
    }

    @Override public VertexConsumer uv(float u, float v) {
        check(Float.floatToRawIntBits(u));
        check(Float.floatToRawIntBits(v));
        if (target != null) target.uv(u, v);
        return this;
    }

    @Override public VertexConsumer overlayCoords(int u, int v) {
        check(u | v << 16);
        if (target != null) target.overlayCoords(u, v);
        return this;
    }

    @Override public VertexConsumer uv2(int u, int v) {
        check(u | v << 16);
        if (target != null) target.uv2(u, v);
        return this;
    }

    @Override public VertexConsumer normal(float x, float y, float z) {
        check(Float.floatToRawIntBits(x));
        check(Float.floatToRawIntBits(y));
        check(Float.floatToRawIntBits(z));
        if (target != null) target.normal(x, y, z);
        return this;
    }

    @Override public void endVertex() {
        check(-1);
        if (target != null) target.endVertex();
    }

    @Override public void defaultColor(int r, int g, int b, int a) { throw new AssertionError(); }
    @Override public void unsetDefaultColor() { throw new AssertionError(); }
}
