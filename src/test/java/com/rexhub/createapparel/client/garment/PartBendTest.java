package com.rexhub.createapparel.client.garment;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PartBendTest {
    @Test
    void elbowKneeAndTorsoMeetAtTheJointAndKeepTheFixedEnd() {
        for (boolean limb : new boolean[]{false, true}) for (float angle : new float[]{-1.4F, .8F, 0F}) {
            var bend = new PartBend(0, 6, 0, 12, limb, .6F, angle);
            var fixed = new Vector3f(1, limb ? 0 : 12, -2);
            bend.transform(fixed);
            assertEquals(new Vector3f(1, limb ? 0 : 12, -2), fixed);
            var a = new Vector3f(1, 6.00001F, -2);
            var b = new Vector3f(1, 5.99999F, -2);
            bend.transform(a);
            bend.transform(b);
            assertTrue(a.isFinite() && b.isFinite() && a.distance(b) < .0001F);
            var end = new Vector3f(0, limb ? 12 : 0, 0);
            bend.transform(end);
            assertEquals(6, end.distance(0, 6, 0), .00001F);
            if (angle != 0) assertTrue(Math.abs(end.z) > 1);
        }
    }

    @Test
    void splitMeshesKeepBothSidesAndReuseOnlyStaticGeometry() throws Exception {
        for (String name : List.of("denim_jacket/right_sleeve_classic", "denim_jacket/left_sleeve_slim",
                "denim_pants/right_leg", "denim_jacket/torso")) {
            float joint = name.contains("leg") ? 6 : 18;
            var model = DualEnvelopeDeformerTest.part(name);
            var prepared = model.hemGeometry();
            var split = prepared.bendQuads(joint);
            assertSame(split, prepared.bendQuads(joint));
            assertTrue(split.stream().anyMatch(q -> q.points().stream().anyMatch(v -> v.y() == joint)), name);
            for (var quad : split) {
                assertFalse(quad.points().stream().anyMatch(v -> v.y() < joint)
                        && quad.points().stream().anyMatch(v -> v.y() > joint), name);
                assertTrue(quad.uv().stream().allMatch(p -> Float.isFinite(p.u()) && Float.isFinite(p.v())));
            }
        }
        var coat = DualEnvelopeDeformerTest.part("coat/chesterfield/torso");
        var pose = DualEnvelopeDeformerTest.pose(coat, DualEnvelopeDeformerTest.player());
        var original = pose.mesh();
        var bent = pose.meshAtBend(18);
        assertTrue(bent.quadCount() > original.quadCount());
        assertSame(bent, pose.meshAtBend(18));
        assertSame(original, pose.mesh());
    }
}
