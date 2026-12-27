package com.rexhub.createapparel.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rexhub.createapparel.apparel.ArmProfile;
import com.rexhub.createapparel.apparel.ChestProfile;
import com.rexhub.createapparel.client.garment.CitizenMaterials;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedPart;
import com.rexhub.createapparel.client.garment.FlexibleGeometryCache;
import com.rexhub.createapparel.client.garment.GarmentRenderContext;
import com.rexhub.createapparel.client.garment.GarmentRenderSource;
import com.rexhub.createapparel.client.garment.LoadoutRenderSnapshot;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.entity.MannequinVariant;
import com.rexhub.createapparel.entity.PosePreset;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.Util;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.WeakHashMap;

public final class MannequinGeometry {
    private static final int MAX_SHAPES = 32;
    private static final int MAX_BUILDS = 2;
    private static final int MAX_VERTICES = 8192;
    private static final int STRIDE = 8;
    private static final List<Shape> SHAPES = new ArrayList<>();
    private static final WeakHashMap<LoadoutRenderSnapshot, Shape> RECENT = new WeakHashMap<>();
    private static int builds;
    private static int searches;
    private static long frame;
    private static long now;
    private static long generation;

    private MannequinGeometry() {}

    public static void clear() {
        SHAPES.clear();
        RECENT.clear();
        builds = 0;
        generation = ClientGarmentAssets.INSTANCE.generation();
    }

    public static void endFrame() {
        builds = 0;
        searches = 0;
        frame++;
        now = Util.getMillis();
        if (frame % 120 == 0 && SHAPES.removeIf(shape -> now - shape.lastUse > 10_000L)) RECENT.clear();
    }

    static boolean render(Mannequin entity, HumanoidModel<?> model, LoadoutRenderSnapshot snapshot,
                          PoseStack stack, CitizenMaterials materials, int light, int overlay) {
        if (generation != ClientGarmentAssets.INSTANCE.generation()) clear();
        var shape = RECENT.get(snapshot);
        if (shape == null || !shape.samePose(entity, model)) {
            shape = find(entity, model, snapshot);
            if (shape == null) return false;
            if (RECENT.size() < 512) RECENT.put(snapshot, shape);
        }
        shape.lastUse = now;
        if (shape.geometry == null) return false;
        shape.geometry.submit(shape.source, stack.last(), materials, light, overlay);
        return true;
    }

    private static Shape find(Mannequin entity, HumanoidModel<?> model, LoadoutRenderSnapshot snapshot) {
        if (searches >= 64) return null;
        searches++;
        for (var shape : SHAPES) {
            if (shape.samePose(entity, model) && shape.source.matches(entity.mannequinState().loadout())) return shape;
        }
        if (builds >= MAX_BUILDS || SHAPES.size() >= MAX_SHAPES) return null;
        builds++;
        var capture = new Capture(snapshot);
        try {
            CommonGarmentRenderer.renderHumanoid(new GarmentRenderContext(model, capture), new PoseStack(), capture, 0, 0);
            var shape = new Shape(entity, model, snapshot, capture.finish());
            SHAPES.add(shape);
            return shape;
        } finally {
            FlexibleGeometryCache.forget(capture);
        }
    }

    private static final class Shape {
        final HumanoidModel<?> model;
        final MannequinVariant variant;
        final PosePreset pose;
        final LoadoutRenderSnapshot source;
        final Geometry geometry;
        long lastUse;

        Shape(Mannequin entity, HumanoidModel<?> model, LoadoutRenderSnapshot source, Geometry geometry) {
            this.model = model;
            variant = entity.variant();
            pose = entity.mannequinState().pose();
            this.source = source;
            this.geometry = geometry;
        }

        boolean samePose(Mannequin entity, HumanoidModel<?> model) {
            return this.model == model && variant == entity.variant() && pose == entity.mannequinState().pose();
        }
    }

    private record Run(ResolvedPart part, int end) {}

    private record Geometry(List<Run> runs, float[] data) {
        void submit(LoadoutRenderSnapshot source, PoseStack.Pose pose, CitizenMaterials materials, int light, int overlay) {
            var point = new Vector3f();
            var normal = new Vector3f();
            int i = 0;
            for (var run : runs) {
                var id = source.texture(run.part);
                materials.prepare(run.part.model(), id);
                var vertices = materials.getBuffer(RenderType.entityCutoutNoCull(id));
                for (; i < run.end; i += STRIDE) {
                    pose.pose().transformPosition(data[i], data[i + 1], data[i + 2], point);
                    pose.normal().transform(data[i + 5], data[i + 6], data[i + 7], normal);
                    vertices.vertex(point.x, point.y, point.z, 1, 1, 1, 1, data[i + 3], data[i + 4],
                            overlay, light, normal.x, normal.y, normal.z);
                }
            }
        }
    }

    private static final class Capture implements GarmentRenderSource, MultiBufferSource, VertexConsumer {
        private final float[] data = new float[MAX_VERTICES * STRIDE];
        private final List<Run> runs = new ArrayList<>();
        private final LoadoutRenderSnapshot source;
        private ResolvedPart next;
        private ResolvedPart part;
        private ResourceLocation texture;
        private boolean valid = true;
        private int size;

        Capture(LoadoutRenderSnapshot source) { this.source = source; }

        @Override public ArmProfile armProfile() { return source.armProfile(); }
        @Override public ChestProfile chestProfile() { return source.chestProfile(); }
        @Override public Optional<ResolvedGarment> garment(GarmentSlot slot) { return source.garment(slot); }

        @Override
        public ResourceLocation texture(ResolvedPart resolved) {
            next = resolved;
            texture = source.texture(resolved);
            return texture;
        }

        private void closeRun() {
            if (runs.size() >= 128) valid = false;
            if (valid && part != null) runs.add(new Run(part, size));
        }

        Geometry finish() {
            closeRun();
            return valid ? new Geometry(List.copyOf(runs), Arrays.copyOf(data, size)) : null;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            closeRun();
            part = next;
            if (part == null || part.model().translucent() || type != RenderType.entityCutoutNoCull(texture)) valid = false;
            return this;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            if (size == data.length) valid = false;
            if (valid) {
                data[size] = (float) x;
                data[size + 1] = (float) y;
                data[size + 2] = (float) z;
            }
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            if (r != 255 || g != 255 || b != 255 || a != 255) valid = false;
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            if (valid) {
                data[size + 3] = u;
                data[size + 4] = v;
            }
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            if (valid) {
                data[size + 5] = x;
                data[size + 6] = y;
                data[size + 7] = z;
            }
            return this;
        }

        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public void endVertex() { if (valid) size += STRIDE; }
        @Override public void defaultColor(int r, int g, int b, int a) { valid = false; }
        @Override public void unsetDefaultColor() { valid = false; }
    }
}
