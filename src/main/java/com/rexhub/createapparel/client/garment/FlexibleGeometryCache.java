package com.rexhub.createapparel.client.garment;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedPart;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import com.rexhub.createapparel.client.garment.GarmentHemGeometry.Quad;
import com.rexhub.createapparel.client.garment.GarmentHemGeometry.Slope;
import com.rexhub.createapparel.garment.GarmentSlot;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.WeakHashMap;

public final class FlexibleGeometryCache {
    private static final int MAX_OWNERS = 1536;
    private static final int MAX_PARTS = 8;
    private static final int MAX_FLOATS = 8192;
    private static final int MAX_MESHES = 256;
    private static final int MAX_FACES = 32768;
    private static final float BODY_HEIGHT = 24;
    private static final IdentityHashMap<List<Quad>, Mesh> MESHES = new IdentityHashMap<>();
    // Snapshot identity scopes the equipment revision, layer order and body profiles.
    private static final WeakHashMap<GarmentRenderSource, FlexibleGeometryCache> OWNERS = new WeakHashMap<>();
    private static int faces;
    // The renderer only enters this path for non-nested draws on the render thread.
    private static final float[] TRANSFORMED = new float[MAX_FLOATS];
    private static final Vector4f POINT = new Vector4f();
    private static final Vector3f NORMAL = new Vector3f();

    private final Entry[] parts = new Entry[MAX_PARTS];
    private int size;
    private int floats;

    private FlexibleGeometryCache() {}

    public static void clear() {
        OWNERS.clear();
        MESHES.clear();
        faces = 0;
    }

    public static void forget(GarmentRenderSource source) {
        OWNERS.remove(source);
    }

    private record Position(Vec3 point, float depth) {}

    static final class Mesh {
        final Position[] positions;
        final int[] indices;
        final float[] uv;
        final int width, height;

        Mesh(List<Quad> quads, int width, int height) {
            this.width = width;
            this.height = height;
            uv = new float[quads.size() * 8];
            var unique = new HashMap<Position, Integer>();
            indices = new int[quads.size() * 4];
            int corner = 0;
            for (var quad : quads) {
                for (int i = 0; i < 4; i++) {
                    var key = new Position(quad.points().get(i), quad.depths().get(i));
                    var tex = quad.uv().get(i);
                    uv[2 * corner] = tex.u() / width;
                    uv[2 * corner + 1] = tex.v() / height;
                    indices[corner++] = unique.computeIfAbsent(key, ignored -> unique.size()) * 3;
                }
            }
            positions = new Position[unique.size()];
            unique.forEach((point, index) -> positions[index] = point);
        }

        int positionCount() {
            return positions.length;
        }

        int floats() {
            return positions.length * 3 + indices.length;
        }
    }

    private Entry entry(ResolvedPart part, GarmentSlot slot, int required) {
        int index = 0;
        while (index < size && (parts[index].part != part || parts[index].slot != slot)) index++;
        if (index == MAX_PARTS) return null;
        int allocated = index == size ? 0 : parts[index].data.length;
        if (required > allocated) {
            if (floats + required - allocated > MAX_FLOATS) return null;
            floats += required - allocated;
            parts[index] = new Entry(part, slot, required);
            if (index == size) size++;
        }
        return parts[index];
    }

    public static boolean render(GarmentRenderSource source, ResolvedPart part, GarmentSlot slot, HumanoidRenderPose pose,
                                 List<Quad> quads, @Nullable Slope slope, @Nullable PartBend bend,
                                 float x, float y, float z, Vector3f scratch, PoseStack.Pose transform,
                                 VertexConsumer vertices, int light, int overlay, int tint) {
        if (quads.isEmpty()) return true;
        var model = part.model();
        var mesh = MESHES.get(quads);
        if (mesh == null) {
            if (MESHES.size() >= MAX_MESHES || faces + quads.size() > MAX_FACES || quads.size() > MAX_FLOATS / 4)
                return false;
            mesh = new Mesh(quads, model.textureWidth(), model.textureHeight());
            MESHES.put(quads, mesh);
            faces += quads.size();
        } else if (mesh.width != model.textureWidth() || mesh.height != model.textureHeight()) {
            return false;
        }
        var owner = OWNERS.get(source);
        if (owner == null) {
            if (OWNERS.size() >= MAX_OWNERS) return false;
            owner = new FlexibleGeometryCache();
            OWNERS.put(source, owner);
        }
        var entry = owner.entry(part, slot, mesh.floats());
        if (entry == null) return false;
        boolean hit = entry.matches(mesh, pose, slope, bend, x, y, z);
        if (!hit) entry.update(mesh, pose, slope, bend, x, y, z, scratch);
        entry.submit(transform, vertices, light, overlay, tint);
        return true;
    }

    static final class Entry {
        private final ResolvedPart part;
        private final GarmentSlot slot;
        private final float[] data;
        private final LegEnvelopeGeometry.Input legs = new LegEnvelopeGeometry.Input();
        private Mesh mesh;
        private DualEnvelopeDeformer.Prepared inner, coat;
        private float clearance;
        private PartBend bend;
        private float restX, restY, restZ;

        Entry(ResolvedPart part, GarmentSlot slot, int floats) {
            this.part = part;
            this.slot = slot;
            this.data = new float[floats];
        }

        boolean matches(Mesh candidate, HumanoidRenderPose pose, @Nullable Slope slope,
                        @Nullable PartBend next, float x, float y, float z) {
            if (mesh != candidate || (bend == null) != (next == null)) return false;
            if (next != null && (Float.compare(restX, x) != 0 || Float.compare(restY, y) != 0
                    || Float.compare(restZ, z) != 0 || !next.sameTransform(bend))) return false;
            if (slope == null) return inner == null;
            // ApparelRenderFrame derives the slope and all enclosed layers from these immutable
            // geometries, the snapshot and the body-relative leg transforms, independent of draw LOD.
            return inner == slope.envelope().geometry()
                    && coat == (slope.coat() == null ? null : slope.coat().geometry())
                    && Float.compare(clearance, slope.clearance()) == 0 && legs.matches(pose.legs());
        }

        void update(Mesh candidate, HumanoidRenderPose pose, @Nullable Slope slope, @Nullable PartBend next,
                    float x, float y, float z, Vector3f point) {
            mesh = null;
            bend = next;
            restX = x;
            restY = y;
            restZ = z;
            inner = slope == null ? null : slope.envelope().geometry();
            coat = slope == null || slope.coat() == null ? null : slope.coat().geometry();
            if (slope != null) {
                clearance = slope.clearance();
                legs.set(pose.legs());
            }
            int offset = 0;
            for (var position : candidate.positions) {
                var p = position.point;
                if (slope == null) point.set(p.x(), p.y(), p.z());
                else slope.shift(p, position.depth, point);
                if (bend != null) {
                    point.set(point.x - x, BODY_HEIGHT - point.y - y, point.z - z);
                    bend.transform(point);
                    point.set(point.x + x, BODY_HEIGHT - point.y - y, point.z + z);
                }
                data[offset++] = point.x;
                data[offset++] = point.y;
                data[offset++] = point.z;
            }
            for (int i = 0; i < candidate.indices.length; i += 4) {
                int a = candidate.indices[i], b = candidate.indices[i + 1], c = candidate.indices[i + 2];
                float ux = data[b] - data[a], uy = data[b + 1] - data[a + 1], uz = data[b + 2] - data[a + 2];
                float vx = data[c] - data[a], vy = data[c + 1] - data[a + 1], vz = data[c + 2] - data[a + 2];
                float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
                float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                data[offset + i + 3] = length;
                if (length < 1e-6F) continue;
                data[offset + i] = nx / length;
                data[offset + i + 1] = -ny / length;
                data[offset + i + 2] = nz / length;
            }
            mesh = candidate;
        }

        private void submitAttributes(PoseStack.Pose pose, VertexConsumer vertices, int light, int overlay, int tint) {
            int normal = mesh.positions.length * 3;
            for (int i = 0; i < mesh.indices.length; i += 4, normal += 4) {
                if (data[normal + 3] < 1e-6F) continue;
                for (int j = i; j < i + 4; j++) {
                    int p = mesh.indices[j];
                    vertices.vertex(pose.pose(), data[p], BODY_HEIGHT - data[p + 1], data[p + 2])
                            .color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255)
                            .uv(mesh.uv[j * 2], mesh.uv[j * 2 + 1]).overlayCoords(overlay).uv2(light)
                            .normal(pose.normal(), data[normal], data[normal + 1], data[normal + 2]).endVertex();
                }
            }
        }

        void submit(PoseStack.Pose pose, VertexConsumer vertices, int light, int overlay, int tint) {
            if (vertices.getClass() != BufferBuilder.class && !(vertices instanceof CitizenMaterials page && page.direct())) {
                submitAttributes(pose, vertices, light, overlay, tint);
                return;
            }
            int normal = mesh.positions.length * 3;
            for (int p = 0; p < normal; p += 3) {
                pose.pose().transform(POINT.set(data[p], BODY_HEIGHT - data[p + 1], data[p + 2], 1));
                TRANSFORMED[p] = POINT.x;
                TRANSFORMED[p + 1] = POINT.y;
                TRANSFORMED[p + 2] = POINT.z;
            }
            float red = (tint >> 16 & 255) / 255F, green = (tint >> 8 & 255) / 255F, blue = (tint & 255) / 255F;
            for (int i = 0; i < mesh.indices.length; i += 4, normal += 4) {
                if (data[normal + 3] < 1e-6F) continue;
                pose.normal().transform(NORMAL.set(data[normal], data[normal + 1], data[normal + 2]));
                for (int j = i; j < i + 4; j++) {
                    int p = mesh.indices[j];
                    vertices.vertex(TRANSFORMED[p], TRANSFORMED[p + 1], TRANSFORMED[p + 2], red, green, blue, 1,
                            mesh.uv[j * 2], mesh.uv[j * 2 + 1], overlay, light,
                            NORMAL.x, NORMAL.y, NORMAL.z);
                }
            }
        }
    }
}
