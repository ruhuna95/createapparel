package com.rexhub.createapparel.client.garment;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkirtBodyEdgeGeometryTest {
    private static final List<String> MODELS = List.of("a_line_skirt/torso", "a_line_skirt_mini/torso",
            "a_line_skirt_midi/torso", "a_line_skirt_long/torso", "a_line_skirt_maxi/torso",
            "pleated_skirt_micro/torso", "pleated_skirt_mini/torso", "pleated_skirt_knee/torso",
            "pleated_skirt_midi/torso", "pleated_skirt_long/torso",
            "flared_skirt_mini/torso", "flared_skirt_knee/torso", "flared_skirt_midi/torso",
            "flared_skirt_long/torso", "flared_skirt_maxi/torso",
            "tight_skirt_micro/torso", "tight_skirt_mini/torso", "tight_skirt_knee/torso",
            "tight_skirt_midi/torso", "tight_skirt_long/torso");

    private static net.minecraft.client.model.PlayerModel<?> crouching() {
        var player = DualEnvelopeDeformerTest.player();
        player.crouching = true;
        player.body.xRot = .5F;
        player.body.y = 3.2F;
        player.leftLeg.y = player.rightLeg.y = 12.2F;
        player.leftLeg.z = player.rightLeg.z = 4;
        return player;
    }

    private static net.minecraft.client.model.PlayerModel<?> aiming() {
        var player = DualEnvelopeDeformerTest.player();
        player.body.setPos(.0005F, .4862F, -1.4438F);
        player.body.setRotation(.2327F, .7733F, .1202F);
        player.rightLeg.setPos(-2.0235F, 12.0093F, 2.0574F);
        player.rightLeg.setRotation(.3065F, .0720F, .0378F);
        player.leftLeg.setPos(2.225F, 12, -2.7195F);
        player.leftLeg.setRotation(-.0833F, -.0036F, -.0435F);
        return player;
    }

    private static Vector3f panelPoint(DualEnvelopeDeformer.Pose pose, float x, float y, float z) {
        var g = pose.geometry();
        float t = (g.top() - y) / (g.top() - g.bottom());
        var result = new Vector3f();
        pose.shift(mix(g.boundary(0, t, true), g.boundary(1, t, true), x), y,
                mix(g.boundary(0, t, false), g.boundary(2, t, false), z), result);
        return result;
    }

    @Test
    void offsetHipsKeepBothLegPanelsStraightFromTheirOwnTopEdgesToTheHem() throws Exception {
        var player = aiming();
        var legs = new LegEnvelopeGeometry(player);
        var bodyInverse = new Matrix4f().translation(player.body.x, player.body.y, player.body.z)
                .rotateZYX(player.body.zRot, player.body.yRot, player.body.xRot).invert();
        var transforms = new Matrix4f[2];
        for (int side = 0; side < 2; side++) {
            var leg = side == 0 ? player.rightLeg : player.leftLeg;
            transforms[side] = new Matrix4f(bodyInverse).translate(leg.x, leg.y, leg.z)
                    .rotateZYX(leg.zRot, leg.yRot, leg.xRot);
        }
        var models = new java.util.ArrayList<>(MODELS);
        models.add("a_line_dress/knee/torso");
        for (String name : models) {
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var g = motion.geometry();
            for (int lod = 0; lod <= 2; lod++) {
                var pose = new DualEnvelopeDeformer.Pose(g, legs, motion.clearance(), true, lod);
                assertTrue(pose.usesBodyEdges(), name);
                var positions = new float[pose.mesh().positionCount() * 3];
                pose.positions(positions, new Vector3f());
                int index = 0;
                for (var quad : pose.quads()) for (Vec3 point : quad.points()) {
                    int offset = pose.mesh().positionIndex(index++) * 3;
                    var actual = new Vector3f(positions[offset], positions[offset + 1], positions[offset + 2]);
                    var expected = new Vector3f();
                    pose.shift(point, expected);
                    assertTrue(actual.isFinite() && expected.equals(actual, .00001F), name);
                }
                for (float x : new float[]{0, .375F, .5F, .625F, 1}) for (float z : new float[]{0, .5F, 1}) {
                    var waist = panelPoint(pose, x, g.top(), z);
                    var rim = panelPoint(pose, x, 12, z);
                    var hem = panelPoint(pose, x, g.bottom(), z);
                    assertTrue(rim.y > hem.y, name);
                    if (x == 0 || x == 1) {
                        var transform = transforms[(int) x];
                        var pivot = transform.transformPosition(new Vector3f(x == 0 ? -.1F : .1F, 0, 0));
                        var axis = transform.transformDirection(new Vector3f(0, 1, 0)).normalize();
                        pivot.y = 24 - pivot.y;
                        axis.y = -axis.y;
                        assertEquals(pivot.dot(axis) - motion.clearance(), rim.dot(axis), .00002F, name);
                        var lateral = transform.transformDirection(new Vector3f(1, 0, 0)).normalize();
                        var depth = transform.transformDirection(new Vector3f(0, 0, 1)).normalize();
                        lateral.y = -lateral.y;
                        depth.y = -depth.y;
                        for (float y : new float[]{12, g.bottom()}) {
                            var outer = panelPoint(pose, x, y, z);
                            var inside = panelPoint(pose, x == 0 ? .375F : .625F, y, z);
                            var edge = panelPoint(pose, x, y, 1).sub(panelPoint(pose, x, y, 0)).normalize();
                            assertTrue(depth.equals(edge, .00002F), name + " leg depth axis");
                            inside.sub(outer).normalize().mul(x == 0 ? 1 : -1);
                            assertTrue(lateral.equals(inside, .00002F), name + " leg width axis");
                        }
                        float rise = Math.max(0, (12 - pivot.y) * axis.y);
                        assertEquals(12 - g.bottom() + rise, hem.dot(axis) - pivot.dot(axis), .00003F, name);
                    }
                    for (float t : new float[]{.125F, .5F, .75F}) {
                        var bodyEdge = new Vector3f(waist.x, 12, waist.z);
                        float split = (g.top() + 12) * .5F;
                        var upper = panelPoint(pose, x, mix(g.top(), split, t), z);
                        var joint = panelPoint(pose, x, mix(split, 12, t), z);
                        var lower = panelPoint(pose, x, mix(12, g.bottom(), t), z);
                        assertTrue(new Vector3f(waist).lerp(bodyEdge, t).equals(upper, .00002F), name);
                        assertTrue(bodyEdge.lerp(rim, t).equals(joint, .00002F), name);
                        assertTrue(new Vector3f(rim).lerp(hem, t).equals(lower, .00002F), name);
                    }
                }
            }
        }
    }

    @Test
    void rotationAloneTurnsEachFaceAndClosesTheExposedTopAtEveryLod() throws Exception {
        var player = DualEnvelopeDeformerTest.player();
        player.body.yRot = .55F;
        player.leftLeg.yRot = -.35F;
        player.rightLeg.yRot = .7F;
        var legs = new LegEnvelopeGeometry(player);
        for (String name : MODELS) for (int lod = 0; lod < 3; lod++) {
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var g = motion.geometry();
            var pose = new DualEnvelopeDeformer.Pose(g, legs, motion.clearance(), true, lod);
            var caps = pose.quads().stream().filter(q -> q.panel().equals("leg_top")).toList();
            assertEquals(2, caps.size(), name);
            var again = new DualEnvelopeDeformer.Pose(g, legs, motion.clearance(), true, lod);
            assertSame(pose.mesh(), again.mesh());
            for (int side = 0; side < 2; side++) {
                var leg = side == 0 ? player.rightLeg : player.leftLeg;
                var transform = new Matrix4f().rotateY(-player.body.yRot)
                        .translate(leg.x, leg.y, leg.z).rotateY(leg.yRot).invert();
                var p = new Vector3f();
                for (int i = 0; i < 4; i++) {
                    pose.shift(caps.get(side).points().get(i), p);
                    transform.transformPosition(p.set(p.x, 24 - p.y, p.z));
                    p.x += side == 0 ? .1F : -.1F;
                    assertEquals(-motion.clearance(), p.y, .00002F, name);
                    assertTrue(i < 2 ? p.x <= -1.9999F : p.x >= 1.9999F, name);
                    assertTrue(i == 0 || i == 3 ? p.z < -2 : p.z > 2, name);
                }
            }
        }
    }

    @Test
    void frontAndBackTravelWithTheLegEvenWhenItStartsAboveTheWaist() throws Exception {
        var motion = DualEnvelopeDeformerTest.part("tight_skirt_knee/torso").legEnvelope().orElseThrow();
        var g = motion.geometry();
        for (float pitch : new float[]{-.7F, 0, .7F}) for (float rise : new float[]{.25F, 1.5F, 3}) {
            var player = DualEnvelopeDeformerTest.player();
            player.leftLeg.y = player.rightLeg.y = 12 - rise;
            player.rightLeg.xRot = pitch;
            player.leftLeg.xRot = -pitch;
            var pose = new DualEnvelopeDeformer.Pose(g, new LegEnvelopeGeometry(player), motion.clearance(), true);
            for (int side = 0; side < 2; side++) {
                float angle = side == 0 ? pitch : -pitch;
                float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
                var front = panelPoint(pose, side, 12, 0);
                var back = panelPoint(pose, side, 12, 1);
                float top = -(12 + rise) * cos;
                assertTrue(-front.y * cos + front.z * sin <= top + .00002F);
                assertTrue(-back.y * cos + back.z * sin <= top + .00002F);
                for (int z = 0; z <= 1; z++) {
                    var start = z == 0 ? front : back;
                    var end = panelPoint(pose, side, g.bottom(), z);
                    float length = 12 - g.bottom() + rise * cos + top - (start.z * sin - start.y * cos);
                    float flare = g.boundary(2 * z, 1, false) - g.boundary(2 * z, 0, false);
                    assertEquals(sin * length + cos * flare, end.z - start.z, .00002F);
                    assertEquals(-cos * length + sin * flare, end.y - start.y, .00002F);
                    if (pitch == 0) {
                        assertEquals(12 + rise + motion.clearance(), start.y, .00001F);
                        assertEquals(g.bottom(), end.y, .00001F);
                    }
                }
            }
        }
    }

    @Test
    void loweringTheTorsoAndRaisingBothLegsGiveTheSameLocalPanels() throws Exception {
        var motion = DualEnvelopeDeformerTest.part("a_line_skirt/torso").legEnvelope().orElseThrow();
        var lowered = DualEnvelopeDeformerTest.player();
        var raised = DualEnvelopeDeformerTest.player();
        lowered.body.y = 2.5F;
        raised.leftLeg.y = raised.rightLeg.y = 9.5F;
        raised.leftLeg.xRot = lowered.leftLeg.xRot = -.55F;
        raised.rightLeg.xRot = lowered.rightLeg.xRot = .35F;
        var a = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(lowered), motion.clearance(), true);
        var b = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(raised), motion.clearance(), true);
        assertTrue(a.usesBodyEdges() && b.usesBodyEdges());
        var pointsA = new float[a.mesh().positionCount() * 3];
        var pointsB = new float[b.mesh().positionCount() * 3];
        a.positions(pointsA, new Vector3f());
        b.positions(pointsB, new Vector3f());
        assertArrayEquals(pointsA, pointsB, .00002F);
    }

    @Test
    void bridgeCoversThighsCrossingTheTorsoCenterWhileCrouchWalking() throws Exception {
        var player = DualEnvelopeDeformerTest.player();
        player.body.setPos(0, .1878F, -1.7635F);
        player.body.setRotation(.2501F, .7767F, .0875F);
        player.rightLeg.setPos(-2.02F, 10.0527F, .2387F);
        player.rightLeg.setRotation(-.1496F, .0782F, -.0215F);
        player.leftLeg.setPos(2.23F, 11.3312F, -.6309F);
        player.leftLeg.setRotation(.5942F, .0217F, -.0378F);
        var legs = new LegEnvelopeGeometry(player);
        var motion = DualEnvelopeDeformerTest.part("a_line_skirt/torso").legEnvelope().orElseThrow();
        var g = motion.geometry();
        var pose = new DualEnvelopeDeformer.Pose(g, legs, motion.clearance(), true);
        for (int side = 0; side < 2; side++) {
            float x = side == 0 ? .375F : .625F;
            var edge = new Vector3f();
            for (float y = 12; y >= g.bottom(); y -= .25F) {
                for (int z = 0; z <= 1; z++) {
                    legs.legPoint(side, side == 0 ? 2 : -2, 12 - y, z == 0 ? -2 : 2, edge);
                    var bridge = panelPoint(pose, x, y, z);
                    var normal = new Vector3f();
                    legs.legPoint(side, side == 0 ? 2 : -2, 12 - y, 0, normal);
                    normal.sub(edge).normalize();
                    assertTrue(bridge.sub(edge).dot(normal) < 0, "Exposed thigh at " + edge);
                }
            }
        }
    }

    @Test
    void movingOneLegOnlyChangesItsPanelAndTheBridge() throws Exception {
        var motion = DualEnvelopeDeformerTest.part("a_line_skirt/torso").legEnvelope().orElseThrow();
        for (int moving = 0; moving < 2; moving++) {
            var player = DualEnvelopeDeformerTest.player();
            var leg = moving == 0 ? player.rightLeg : player.leftLeg;
            leg.z = -.25F;
            var before = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(player),
                    motion.clearance(), true);
            leg.y -= 1;
            leg.z = -2;
            leg.xRot = -.5F;
            var after = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(player),
                    motion.clearance(), true);
            float hem = motion.geometry().bottom();
            assertTrue(panelPoint(after, moving, hem, 0).z < panelPoint(before, moving, hem, 0).z - 1);
            assertTrue(panelPoint(after, .5F, hem, 0).z < panelPoint(before, .5F, hem, 0).z - 1);
            for (float y : new float[]{13, 12, 10, hem}) for (float z : new float[]{0, .5F, 1}) {
                assertEquals(panelPoint(before, 1 - moving, y, z), panelPoint(after, 1 - moving, y, z));
                var middle = panelPoint(after, .375F, y, z).lerp(panelPoint(after, .625F, y, z), .5F);
                assertTrue(middle.equals(panelPoint(after, .5F, y, z), .00002F));
            }
            leg.setPos(moving == 0 ? -1.9F : 1.9F, 12, 0);
            leg.xRot = 0;
            var rest = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(player),
                    motion.clearance(), true);
            assertFalse(rest.usesBodyEdges());
            assertFalse(rest.changed());
        }
    }

    @Test
    void raisedLegCrossingTheWaistStaysInsideTheMainPanelAndCoat() throws Exception {
        var player = DualEnvelopeDeformerTest.player();
        player.body.setPos(-.1597F, -.9297F, -1);
        player.body.setRotation(.144F, .0774F, .0172F);
        player.rightLeg.setPos(-2.0207F, 10.4062F, 2.6127F);
        player.rightLeg.setRotation(.7045F, .0497F, -.0014F);
        player.leftLeg.setPos(1.9395F, 9.9101F, -1.739F);
        player.leftLeg.setRotation(-.4769F, -.0156F, -.0148F);
        var legs = new LegEnvelopeGeometry(player);
        var skirt = DualEnvelopeDeformerTest.part("a_line_skirt/torso").legEnvelope().orElseThrow();
        var coat = DualEnvelopeDeformerTest.part("coat/trench/torso").legEnvelope().orElseThrow();
        var inner = new DualEnvelopeDeformer.Pose(skirt.geometry(), legs, skirt.clearance(), true);
        var outer = new DualEnvelopeDeformer.Pose(coat.geometry(), legs, coat.clearance());
        outer.enclose(inner, .05F);
        for (int side = 0; side < 2; side++) {
            var lateral = new Vector3f();
            var depth = new Vector3f();
            var pivot = new Vector3f();
            legs.legPoint(side, 0, 0, 0, pivot);
            legs.legPoint(side, 1, 0, 0, lateral);
            legs.legPoint(side, 0, 0, 1, depth);
            lateral.sub(pivot).normalize();
            depth.sub(pivot).normalize();
            float sign = side == 0 ? -1 : 1;
            for (float y = 12; y >= Math.max(skirt.geometry().bottom(), coat.geometry().bottom()); y -= .25F) {
                var min = panelPoint(inner, side, y, 0);
                var max = panelPoint(inner, side, y, 1);
                var outerMin = panelPoint(outer, side, y, 0);
                var outerMax = panelPoint(outer, side, y, 1);
                assertTrue(sign * outerMin.dot(lateral) > sign * min.dot(lateral));
                assertTrue(outerMin.dot(depth) < min.dot(depth) && outerMax.dot(depth) > max.dot(depth));
                for (int i = 0; i < 4; i++) {
                    var corner = new Vector3f();
                    legs.legPoint(side, (i & 1) == 0 ? -2 : 2, 0, i < 2 ? -2 : 2, corner);
                    assertTrue(sign * min.dot(lateral) > sign * corner.dot(lateral));
                    assertTrue(min.dot(depth) < corner.dot(depth) && max.dot(depth) > corner.dot(depth));
                }
            }
            for (float z : new float[]{-1.95F, 0, 1.95F}) {
                var p = new Vector3f(sign * 4, 12, z);
                float outside = sideOuter(inner, side, p);
                assertTrue(sign * outside > 4, "Exposed torso bottom at " + p + " x=" + outside);
            }
        }
    }

    @Test
    void rearStartsAtTheTorsoEdgeAndFrontStartsAtEachPosedLegEdge() throws Exception {
        for (String name : MODELS) {
            var player = crouching();
            player.rightLeg.xRot = .6F;
            player.leftLeg.xRot = -.3F;
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var legs = new LegEnvelopeGeometry(player);
            var pose = new DualEnvelopeDeformer.Pose(motion.geometry(), legs, motion.clearance(), true);
            assertTrue(pose.usesBodyEdges(), name);
            var g = pose.geometry();
            float ring = (g.top() - 12) / (g.top() - g.bottom());
            var actual = new Vector3f();
            var expected = new Vector3f();
            for (int side = 0; side < 2; side++) {
                pose.shift(g.boundary(side, ring, true), 12, g.boundary(2, ring, false), actual);
                assertEquals(new Vector3f(g.boundary(side, 0, true), 12, g.boundary(2, 0, false)), actual, name);
                legs.frontEdge(side, side, legs.torsoFront() - g.boundary(0, 0, false), expected);
                expected.x += (side == 0 ? -1 : 1) * motion.clearance();
                expected.x = side == 0 ? Math.min(expected.x, g.boundary(side, 0, true))
                        : Math.max(expected.x, g.boundary(side, 0, true));
                pose.shift(g.boundary(side, ring, true), 12, g.boundary(0, ring, false), actual);
                assertEquals(expected.x, actual.x, .00001F, name);
                assertEquals(expected.y, actual.y, .00001F, name);
                assertEquals(expected.z, actual.z, .00001F, name);
            }
        }
    }

    @Test
    void waistbandRemainsFixedAndConnectionsAreSplitAndCachedWithInterpolatedUv() throws Exception {
        for (String name : MODELS) {
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var g = motion.geometry();
            var pose = new DualEnvelopeDeformer.Pose(g, new LegEnvelopeGeometry(crouching()), motion.clearance(), true);
            var again = new DualEnvelopeDeformer.Pose(g, new LegEnvelopeGeometry(crouching()), motion.clearance(), true);
            assertSame(pose.quads(), again.quads(), name);
            assertTrue(pose.quads().size() >= g.quads().size(), name);
            var moved = new Vector3f();
            for (var quad : pose.quads()) for (Vec3 p : quad.points()) {
                pose.shift(p, moved);
                assertTrue(moved.isFinite(), name);
                if (p.y() >= g.top()) assertEquals(new Vector3f(p.x(), p.y(), p.z()), moved, name);
                for (var uv : quad.uv()) assertTrue(Float.isFinite(uv.u()) && Float.isFinite(uv.v()), name);
            }
            assertTrue(pose.quads().stream().flatMap(q -> q.points().stream()).anyMatch(p -> p.y() == 12), name);
            assertFalse(pose.quads().stream().anyMatch(q -> q.points().stream().anyMatch(p -> p.y() < 12)
                    && q.points().stream().anyMatch(p -> p.y() > 12)), name + " unsplit body-edge crease");
        }
    }

    @Test
    void crouchingKeepsTheUntwistedLengthAndStraightPanelsAfterTheConnection() throws Exception {
        for (String name : MODELS) for (float pitch : new float[]{-.7F, 0, .7F}) for (float yaw : new float[]{0, -.25F, .25F}) {
            var player = crouching();
            player.rightLeg.xRot = pitch;
            player.leftLeg.xRot = -pitch;
            player.body.yRot = yaw;
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var g = motion.geometry();
            var pose = new DualEnvelopeDeformer.Pose(g, new LegEnvelopeGeometry(player), motion.clearance(), true);
            for (float x : new float[]{0, .375F, .5F, .625F, 1}) for (float z : new float[]{0, .25F, .5F, .75F, 1}) {
                float cut = (g.top() - 12) / (g.top() - g.bottom());
                var waist = new Vector3f(mix(g.boundary(0, 0, true), g.boundary(1, 0, true), x), g.top(),
                        mix(g.boundary(0, 0, false), g.boundary(2, 0, false), z));
                var root = new Vector3f();
                var hem = new Vector3f();
                float hemX = mix(g.boundary(0, 1, true), g.boundary(1, 1, true), x);
                float hemZ = mix(g.boundary(0, 1, false), g.boundary(2, 1, false), z);
                pose.shift(mix(g.boundary(0, cut, true), g.boundary(1, cut, true), x), 12,
                        mix(g.boundary(0, cut, false), g.boundary(2, cut, false), z), root);
                pose.shift(hemX, g.bottom(), hemZ, hem);
                if (yaw == 0) {
                    assertEquals(waist.distance(hemX, g.bottom(), hemZ), waist.distance(root) + root.distance(hem), .00002F, name);
                } else {
                    var edge = panelPoint(pose, x, (g.top() + 12) * .5F, z);
                    assertTrue(edge.equals(new Vector3f(waist.x, 12, waist.z), .00002F), name);
                }
                assertTrue(root.distance(hem) > 0, name + " collapsed main panel");
                float remaining = root.distance(hem);
                var point = new Vector3f();
                for (float progress : new float[]{.0001F, .125F, .5F}) {
                    float ring = mix(cut, 1, progress);
                    pose.shift(mix(g.boundary(0, ring, true), g.boundary(1, ring, true), x),
                            mix(g.top(), g.bottom(), ring),
                            mix(g.boundary(0, ring, false), g.boundary(2, ring, false), z), point);
                    assertEquals(remaining * progress, root.distance(point), .00004F,
                            name + " main length at " + progress + " yaw=" + yaw);
                }
            }
        }
    }

    @Test
    void crouchingSideTrianglesStayOutsideTheLowerTorso() throws Exception {
        for (String name : MODELS) for (float pitch : new float[]{0, -.5F, .5F}) {
            for (float yaw : new float[]{0, -.25F, .25F}) {
                var player = crouching();
                player.rightLeg.xRot = pitch;
                player.leftLeg.xRot = -pitch;
                player.body.yRot = yaw;
                var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
                var pose = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(player), motion.clearance(), true);
                for (int side = 0; side < 2; side++) {
                    for (float y : new float[]{12.05F, 12.5F, 13, 13.5F, 13.95F}) {
                        for (float z : new float[]{-1.9F, -1, 0, 1, 1.9F}) {
                            var point = new Vector3f(side == 0 ? -4 : 4, y, z);
                            float outer = sideOuter(pose, side, point);
                            assertTrue(Float.isFinite(outer), name + " missing torso side at " + point
                                    + " pitch=" + pitch + " yaw=" + yaw);
                            assertTrue(side == 0 ? outer < point.x : outer > point.x,
                                    name + " exposed torso at " + point + " clothX=" + outer
                                            + " pitch=" + pitch + " yaw=" + yaw);
                        }
                    }
                }
            }
        }
    }

    @Test
    void crouchingSideTrianglesCoverTheUpperLegsWhileWalking() throws Exception {
        for (String name : MODELS) for (float pitch : new float[]{-.5F, 0, .5F}) {
            var player = crouching();
            player.rightLeg.xRot = pitch;
            player.leftLeg.xRot = -pitch;
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var pose = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(player), motion.clearance(), true);
            var inverse = new Matrix4f().translation(player.body.x, player.body.y, player.body.z)
                    .rotateZYX(player.body.zRot, player.body.yRot, player.body.xRot).invert();
            for (int side = 0; side < 2; side++) {
                var leg = side == 0 ? player.rightLeg : player.leftLeg;
                var matrix = new Matrix4f(inverse).mul(new Matrix4f().translation(leg.x, leg.y, leg.z)
                        .rotateZYX(leg.zRot, leg.yRot, leg.xRot));
                for (float z : new float[]{-1.8F, 0, 1.8F}) for (float along : new float[]{.25F, .5F, 1}) {
                    var p = matrix.transformPosition(new Vector3f(side == 0 ? -1.95F : 1.95F, along, z));
                    p.y = 24 - p.y;
                    float outer = sideOuter(pose, side, p);
                    assertTrue(Float.isFinite(outer), name + " missing side at " + p + " pitch=" + pitch);
                    assertTrue(side == 0 ? outer <= p.x : outer >= p.x, name + " exposed side at " + p);
                }
            }
        }
    }

    static float sideOuter(DualEnvelopeDeformer.Pose pose, int side, Vector3f p) {
        return sideOuter(pose, side, p, new Matrix4f());
    }

    private static float sideOuter(DualEnvelopeDeformer.Pose pose, int side, Vector3f p, Matrix4f space) {
        float outer = Float.NaN;
        var a = new Vector3f(); var b = new Vector3f(); var c = new Vector3f();
        for (var quad : pose.quads()) {
            if (!quad.panel().equals(side == 0 ? "right_side" : "left_side")) continue;
            for (int[] indices : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
                pose.shift(quad.points().get(indices[0]), a);
                pose.shift(quad.points().get(indices[1]), b);
                pose.shift(quad.points().get(indices[2]), c);
                space.transformPosition(a);
                space.transformPosition(b);
                space.transformPosition(c);
                float denominator = (b.z - c.z) * (a.y - c.y) + (c.y - b.y) * (a.z - c.z);
                if (Math.abs(denominator) < 1e-8F) continue;
                float u = ((b.z - c.z) * (p.y - c.y) + (c.y - b.y) * (p.z - c.z)) / denominator;
                float v = ((c.z - a.z) * (p.y - c.y) + (a.y - c.y) * (p.z - c.z)) / denominator;
                if (u < -.00001F || v < -.00001F || u + v > 1.00001F) continue;
                float x = u * a.x + v * b.x + (1 - u - v) * c.x;
                outer = Float.isFinite(outer) ? (side == 0 ? Math.min(outer, x) : Math.max(outer, x)) : x;
            }
        }
        return outer;
    }

    @Test
    void upperHemCachesSeparateTheFixedWaistAndBodyEdgeCrease() throws Exception {
        var motion = DualEnvelopeDeformerTest.part("a_line_skirt/torso").legEnvelope().orElseThrow();
        var standing = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(DualEnvelopeDeformerTest.player()),
                motion.clearance(), true);
        var crouching = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(crouching()), motion.clearance(), true);
        for (String name : List.of("t_shirt/torso", "shirt/torso", "denim_jacket/torso", "coat/chesterfield/torso")) {
            var upper = DualEnvelopeDeformerTest.part(name).hemGeometry();
            var rest = upper.quads(GarmentHemGeometry.dualSlope(standing));
            var crouched = upper.quads(GarmentHemGeometry.dualSlope(crouching));
            assertNotSame(rest, crouched, name);
            assertSame(rest, upper.quads(GarmentHemGeometry.dualSlope(standing)), name);
            assertSame(crouched, upper.quads(GarmentHemGeometry.dualSlope(crouching)), name);
            assertFalse(crouched.stream().anyMatch(q -> q.points().stream().anyMatch(p -> p.y() < 12)
                    && q.points().stream().anyMatch(p -> p.y() > 12)), name + " unsplit upper hem");
        }
    }

    @Test
    void frontBridgeCoversBothInnerThighsDuringCrouchingSteps() throws Exception {
        for (String name : MODELS) for (float pitch : new float[]{-.5F, 0, .5F}) {
            var player = crouching();
            player.rightLeg.xRot = pitch;
            player.leftLeg.xRot = -pitch;
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var pose = new DualEnvelopeDeformer.Pose(motion.geometry(), new LegEnvelopeGeometry(player), motion.clearance(), true);
            var inverse = new Matrix4f().translation(player.body.x, player.body.y, player.body.z)
                    .rotateZYX(player.body.zRot, player.body.yRot, player.body.xRot).invert();
            for (int side = 0; side < 2; side++) {
                var leg = side == 0 ? player.rightLeg : player.leftLeg;
                var matrix = new Matrix4f(inverse).mul(new Matrix4f().translation(leg.x, leg.y, leg.z)
                        .rotateZYX(leg.zRot, leg.yRot, leg.xRot));
                for (float across : new float[]{-1.8F, 0, 1.8F}) for (float along : new float[]{.25F, .5F, 1}) {
                    var p = matrix.transformPosition(new Vector3f(across, along, -1.95F));
                    p.y = 24 - p.y;
                    float hem = frontHemHeight(pose, p.x);
                    if (Float.isFinite(hem) && p.y < hem) continue;
                    float outer = frontSurface(pose, p);
                    assertTrue(Float.isFinite(outer), name + " missing front at " + p + " pitch=" + pitch);
                    assertTrue(outer <= p.z, name + " exposed front at " + p + " clothZ=" + outer + " pitch=" + pitch);
                }
            }
        }
    }

    private static float frontSurface(DualEnvelopeDeformer.Pose pose, Vector3f p) {
        float outer = Float.NaN;
        var a = new Vector3f(); var b = new Vector3f(); var c = new Vector3f();
        for (var quad : pose.quads()) {
            if (!quad.panel().startsWith("front_")) continue;
            for (int[] indices : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
                pose.shift(quad.points().get(indices[0]), a);
                pose.shift(quad.points().get(indices[1]), b);
                pose.shift(quad.points().get(indices[2]), c);
                float denominator = (b.x - c.x) * (a.y - c.y) + (c.y - b.y) * (a.x - c.x);
                if (Math.abs(denominator) < 1e-8F) continue;
                float u = ((b.x - c.x) * (p.y - c.y) + (c.y - b.y) * (p.x - c.x)) / denominator;
                float v = ((c.x - a.x) * (p.y - c.y) + (a.y - c.y) * (p.x - c.x)) / denominator;
                if (u < -.00001F || v < -.00001F || u + v > 1.00001F) continue;
                float z = u * a.z + v * b.z + (1 - u - v) * c.z;
                outer = Float.isFinite(outer) ? Math.min(outer, z) : z;
            }
        }
        return outer;
    }

    private static float frontHemHeight(DualEnvelopeDeformer.Pose pose, float x) {
        float height = Float.NaN;
        var a = new Vector3f(); var b = new Vector3f();
        for (var quad : pose.quads()) {
            if (!quad.panel().startsWith("front_") || quad.points().get(0).y() != pose.geometry().bottom()) continue;
            pose.shift(quad.points().get(0), a);
            pose.shift(quad.points().get(3), b);
            float t = (x - a.x) / (b.x - a.x);
            if (!(t >= 0 && t <= 1)) continue;
            float y = mix(a.y, b.y, t);
            height = Float.isFinite(height) ? Math.min(height, y) : y;
        }
        return height;
    }

    @Test
    void sittingKeepsTheRearHemAlongBothThighsAndCoversTheirSides() throws Exception {
        for (String name : MODELS) {
            var player = DualEnvelopeDeformerTest.player();
            player.leftLeg.setRotation(-1.4137167F, -.31415927F, -.07853982F);
            player.rightLeg.setRotation(-1.4137167F, .31415927F, .07853982F);
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var g = motion.geometry();
            for (boolean riding : new boolean[]{false, true}) {
                player.riding = riding;
                var legs = new LegEnvelopeGeometry(player);
                var seated = new DualEnvelopeDeformer.Pose(g, legs, motion.clearance(), true);
                assertTrue(seated.usesBodyEdges(), name);
                for (int side = 0; side < 2; side++) {
                    var axis = new Vector3f();
                    legs.axis(side, axis);
                    var rear = panelPoint(seated, side, g.bottom(), 1).sub(panelPoint(seated, side, 12, 1));
                    assertTrue(rear.z < -Math.abs(rear.y), name + " drooping rear " + rear);
                    assertTrue(rear.dot(axis) >= 12 - g.bottom() - .0001F, name);
                    // A body-X ray can leave a flared skirt through the hem before it hits the side.
                    var leg = side == 0 ? player.rightLeg : player.leftLeg;
                    var legSpace = new Matrix4f().translation(leg.x, leg.y, leg.z)
                            .rotateZYX(leg.zRot, leg.yRot, leg.xRot).invert()
                            .scale(1, -1, 1).translate(0, -24, 0);
                    for (float z : new float[]{-2, 0, 2}) {
                        for (float along = 0; along < 12 - g.bottom(); along += .5F) {
                            var p = new Vector3f(side == 0 ? -2.1F : 2.1F, along, z);
                            float outside = sideOuter(seated, side, p, legSpace);
                            assertTrue(side == 0 ? outside < p.x : outside > p.x, name + " thigh at " + p + " outer=" + outside);
                        }
                    }
                }
            }
        }
    }

    @Test
    void layeredCoatsStayOutsideCrouchingConnectionsAndMainPanels() throws Exception {
        for (String name : List.of("a_line_skirt/torso", "tight_skirt_micro/torso", "flared_skirt_long/torso")) {
            var player = crouching();
            player.rightLeg.xRot = .4F;
            player.leftLeg.xRot = -.4F;
            var legs = new LegEnvelopeGeometry(player);
            var motion = DualEnvelopeDeformerTest.part(name).legEnvelope().orElseThrow();
            var inner = new DualEnvelopeDeformer.Pose(motion.geometry(), legs, motion.clearance(), true);
            for (String coatName : List.of("chesterfield", "trench", "duffle", "pea")) {
                var coat = DualEnvelopeDeformerTest.part("coat/" + coatName + "/torso").legEnvelope().orElseThrow();
                var outer = new DualEnvelopeDeformer.Pose(coat.geometry(), legs, coat.clearance() + .05F);
                outer.enclose(inner, .05F);
                for (int side = 0; side < 2; side++) for (boolean front : new boolean[]{true, false}) {
                    for (float y = 8; y <= 13.5F; y += .5F) {
                        var a = edgeAtHeight(inner, side, front, y);
                        var b = edgeAtHeight(outer, side, front, y);
                        if (a == null || b == null) continue;
                        assertTrue(side == 0 ? b.x <= a.x + .001F : b.x >= a.x - .001F,
                                name + " " + coatName + " x y=" + y + " inner=" + a + " outer=" + b);
                        assertTrue(front ? b.z <= a.z + .001F : b.z >= a.z - .001F,
                                name + " " + coatName + " z y=" + y + " inner=" + a + " outer=" + b);
                    }
                }
            }
        }
    }

    private static Vector3f edgeAtHeight(DualEnvelopeDeformer.Pose pose, int side, boolean front, float height) {
        var g = pose.geometry();
        var point = new Vector3f();
        pose.shift(g.boundary(side, 1, true), g.bottom(), g.boundary(front ? 0 : 2, 1, false), point);
        if (height < point.y) return null;
        float low = 0, high = 1;
        for (int i = 0; i < 30; i++) {
            float t = (low + high) / 2;
            pose.shift(g.boundary(side, t, true), mix(g.top(), g.bottom(), t), g.boundary(front ? 0 : 2, t, false), point);
            if (point.y > height) low = t; else high = t;
        }
        return point;
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
}
