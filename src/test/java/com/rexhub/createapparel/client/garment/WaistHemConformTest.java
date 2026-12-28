package com.rexhub.createapparel.client.garment;

import com.google.gson.JsonParser;
import com.rexhub.createapparel.apparel.ArmProfile;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.GarmentPartModel;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedPart;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import com.rexhub.createapparel.client.model.CitizenModel;
import com.rexhub.createapparel.garment.GarmentDefinition;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class WaistHemConformTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/createapparel");

    private static ResolvedGarment pants(String family) throws Exception {
        var parts = new ArrayList<ResolvedPart>();
        for (String name : List.of("torso", "left_leg", "right_leg")) {
            parts.add(new ResolvedPart(name, DualEnvelopeDeformerTest.part(family + "/" + name), null));
        }
        return new ResolvedGarment(null, null, List.copyOf(parts));
    }

    private static ApparelRenderFrame frame(ResolvedGarment bottom, HumanoidModel<?> model) {
        return new ApparelRenderFrame(slot -> slot == GarmentSlot.BOTTOM ? Optional.of(bottom) : Optional.empty(), model);
    }

    @Test
    void ordinaryHemsFollowBothStridesAndStayOnTheRigidWaistWhenHipsTranslate() throws Exception {
        var player = DualEnvelopeDeformerTest.player();
        var skirt = DualEnvelopeDeformerTest.part("a_line_skirt/torso");
        var bottom = new ResolvedGarment(null, null, List.of(new ResolvedPart("torso", skirt, null)));
        var denim = pants("denim_pants");
        var rest = frame(bottom, player).skirtSlope().orElseThrow();
        for (boolean translated : new boolean[]{false, true}) {
            for (int stride : new int[]{-1, 1}) {
                player.rightLeg.setRotation(.7F * stride, .005F, .005F);
                player.leftLeg.setRotation(-.7F * stride, -.005F, -.005F);
                player.rightLeg.z = translated ? 2 * stride : 0;
                player.leftLeg.z = translated ? -2 * stride : 0;
                var walking = frame(bottom, player);
                var slope = walking.skirtSlope().orElseThrow();
                assertSame(walking.envelope(skirt).orElseThrow(), slope.envelope());
                assertEquals(translated, slope.envelope().usesBodyEdges());
                assertTrue(frame(denim, player).skirtSlope().isPresent());
                for (var slot : List.of(GarmentSlot.TOP, GarmentSlot.OUTER)) {
                    var name = slot == GarmentSlot.TOP ? "t_shirt/torso" : "denim_jacket/torso";
                    var hem = DualEnvelopeDeformerTest.part(name).hemGeometry();
                    assertTrue(hem.applies("torso", slot, slope));
                    boolean moved = false;
                    for (var quad : hem.quads(slope)) for (int i = 0; i < 4; i++) {
                        var point = quad.points().get(i);
                        float depth = quad.depths().get(i);
                        var current = slope.forSlot(slot).shift(point, depth);
                        if (depth == 0 || translated) assertEquals(point, current);
                        if (!translated && point.y() == hem.hem()) {
                            var standing = rest.forSlot(slot).shift(point, depth);
                            moved |= Math.abs(current.z() - standing.z()) > .05F;
                        }
                    }
                    if (!translated) assertTrue(moved, name + " stride=" + stride);
                }
            }
        }
        player.leftLeg.resetPose();
        player.rightLeg.resetPose();
        assertFalse(frame(bottom, player).skirtSlope().orElseThrow().envelope().changed());
    }

    @Test
    void ordinaryHemsFollowTheFoldedSkirtWhenTwistingAndSitting() throws Exception {
        var player = DualEnvelopeDeformerTest.player();
        var skirt = DualEnvelopeDeformerTest.part("a_line_skirt/torso");
        var bottom = new ResolvedGarment(null, null, List.of(new ResolvedPart("torso", skirt, null)));
        player.body.yRot = .55F;
        var twisted = frame(bottom, player);
        assertSame(twisted.envelope(skirt).orElseThrow(), twisted.skirtSlope().orElseThrow().envelope());
        player.body.yRot = 0;
        player.riding = true;
        player.leftLeg.setRotation(-1.4137167F, -.31415927F, -.07853982F);
        player.rightLeg.setRotation(-1.4137167F, .31415927F, .07853982F);
        var seated = frame(bottom, player);
        var envelope = seated.envelope(skirt).orElseThrow();
        assertTrue(envelope.usesBodyEdges());
        var slope = seated.skirtSlope().orElseThrow();
        assertSame(envelope, slope.envelope());
        var rear = new Vec3(-4.005F, 12, 2.25F);
        for (var slot : List.of(GarmentSlot.TOP, GarmentSlot.OUTER)) {
            var moved = slope.forSlot(slot).shift(rear, 2);
            assertTrue(moved.y() < rear.y(), slot + " hem did not follow the seated fold");
            assertEquals(rear, slope.forSlot(slot).shift(rear, 0));
        }
        assertTrue(frame(pants("denim_pants"), player).skirtSlope().isPresent());
        player.riding = false;
        player.leftLeg.resetPose();
        player.rightLeg.resetPose();
        assertTrue(frame(bottom, player).skirtSlope().isPresent());
    }

    private static ResolvedGarment torso(GarmentPartModel part) {
        return new ResolvedGarment(null, null, List.of(new ResolvedPart("torso", part, null)));
    }

    @Test
    void coatAndJacketDecorationShareWaistDisplacementAcrossLayers() throws Exception {
        var skirt = torso(DualEnvelopeDeformerTest.part("a_line_skirt/torso"));
        var denim = pants("denim_pants");
        var shirt = DualEnvelopeDeformerTest.part("t_shirt/torso");
        var jacket = DualEnvelopeDeformerTest.part("denim_jacket/torso");
        var suit = DualEnvelopeDeformerTest.part("jacket/torso");
        var hoodie = DualEnvelopeDeformerTest.part("hoodie_outer/torso_zipup");
        for (String family : List.of("chesterfield", "trench", "pea", "duffle")) {
            var coat = DualEnvelopeDeformerTest.part("coat/" + family + "/torso");
            for (var bottom : List.of(skirt, denim)) {
                var model = DualEnvelopeDeformerTest.player();
                var clothes = java.util.Map.of(GarmentSlot.BOTTOM, bottom, GarmentSlot.TOP, torso(shirt),
                        GarmentSlot.OUTER, torso(jacket), GarmentSlot.COAT, torso(coat));
                for (int stride : new int[]{0, 1, -1}) {
                    model.rightLeg.xRot = stride * .75F;
                    model.leftLeg.xRot = -model.rightLeg.xRot;
                    var frame = new ApparelRenderFrame(slot -> Optional.ofNullable(clothes.get(slot)), model);
                    var slope = frame.skirtSlope().orElseThrow();
                    var cover = frame.envelope(coat).orElseThrow();
                    assertSame(cover, slope.coat());
                    var g = cover.geometry();
                    for (var part : List.of(shirt, jacket, hoodie, suit)) {
                        var slot = part == shirt ? GarmentSlot.TOP : GarmentSlot.OUTER;
                        for (var shell : part.elements()) {
                            for (var p : shell.corners()) {
                                if (p.y() > 14) continue;
                                int side = p.x() > 0 ? 1 : 0, face = p.z() > 0 ? 2 : 0;
                                var edge = new Vector3f();
                                float t = (g.top() - p.y()) / (g.top() - g.bottom());
                                cover.shift(g.boundary(side, t, true), p.y(), g.boundary(face, t, false), edge);
                                var actual = slope.forSlot(slot).shift(p, 14 - p.y());
                                assertEquals(edge.y, actual.y(), 1e-5F);
                                assertTrue(Math.abs(actual.x()) < Math.abs(edge.x), part.id().toString());
                                assertTrue(Math.abs(actual.z()) < Math.abs(edge.z), part.id().toString());
                            }
                        }
                    }
                }
                model.body.yRot = .55F;
                model.leftLeg.z = -1.5F;
                var twisted = new ApparelRenderFrame(slot -> Optional.ofNullable(clothes.get(slot)), model);
                var slope = twisted.skirtSlope().orElseThrow().forSlot(GarmentSlot.OUTER);
                assertTrue(slope.coat().usesLegTop());
                for (var quad : jacket.hemGeometry().quads(slope)) for (int i = 0; i < 4; i++) {
                    var point = quad.points().get(i);
                    var fixed = slope.shift(point, 0);
                    assertEquals(point.y(), fixed.y());
                    assertEquals(point.z(), fixed.z());
                    assertEquals(point.x(), fixed.x(), .005F);
                    assertEquals(fixed, slope.shift(point, quad.depths().get(i)));
                }
            }
        }
    }

    @Test
    void everyOrdinaryTopHasCommonWaistSeparationFromDenimAndSlacks() throws Exception {
        var tops = new LinkedHashMap<ResourceLocation, GarmentPartModel>();
        try (var files = Files.list(Path.of("src/main/resources/data/createapparel/garments"))) {
            for (var path : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var definition = GarmentDefinition.fromJson(ResourceLocation.parse("createapparel:waist_test"),
                        JsonParser.parseString(Files.readString(path)).getAsJsonObject());
                if (!definition.allowedSlots().contains(GarmentSlot.TOP)) continue;
                var template = ClientGarmentAssetLoader.parseTemplate(definition.modelTemplate(),
                        JsonParser.parseString(Files.readString(ASSETS.resolve("garment_models/templates/"
                                + definition.modelTemplate().getPath() + ".json"))).getAsJsonObject());
                for (var variant : template.variants().values()) for (var entry : variant.entrySet()) {
                    if (!entry.getKey().equals("torso") && !entry.getKey().equals("torso_opened")) continue;
                    if (!tops.containsKey(entry.getValue())) tops.put(entry.getValue(),
                            DualEnvelopeDeformerTest.part(entry.getValue().getPath()));
                }
            }
        }
        assertTrue(tops.size() >= 13);
        for (String family : List.of("denim_pants", "slacks")) {
            var bottom = pants(family);
            var slope = frame(bottom, DualEnvelopeDeformerTest.player()).skirtSlope().orElseThrow();
            for (var upper : tops.values()) {
                if (upper.legEnvelope().isPresent()) continue;
                assertTrue(upper.hemGeometry().applies("torso", GarmentSlot.TOP, slope), upper.id().toString());
                var shell = upper.elements().get(0);
                float y = Math.max(shell.from().y(), 12F);
                var moved = new Vector3f();
                float depth = Math.max(upper.hemGeometry().hem() + 2, slope.min().y()) - y;
                var surface = slope.forSlot(GarmentSlot.TOP);
                float gap = .025F * Math.min(1, depth / 2);
                surface.shift(new Vec3(shell.to().x(), y, 0), depth, moved);
                assertTrue(moved.x >= 4.005F + gap - .00001F, upper.id() + " side: " + moved);
                surface.shift(new Vec3(0, y, shell.from().z()), depth, moved);
                assertTrue(moved.z <= -2.249F - gap + .00001F, upper.id() + " front: " + moved);
                surface.shift(new Vec3(0, y, shell.to().z()), depth, moved);
                assertTrue(moved.z >= 2.249F + gap - .00001F, upper.id() + " rear: " + moved);
            }
        }
    }

    @Test
    void matchingPlayerAndCitizenPosesShareExactlyTheSameWaistGeometry() throws Exception {
        for (var profile : ArmProfile.values()) for (String family : List.of("denim_pants", "slacks")) {
            var bottom = pants(family);
            boolean slim = profile == ArmProfile.SLIM;
            var player = new PlayerModel<>(LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64)
                    .bakeRoot(), slim);
            var citizen = new CitizenModel(CitizenModel.createBodyLayer().bakeRoot());
            for (int pose = 0; pose < 4; pose++) {
                player.crouching = pose == 2;
                player.riding = pose == 3;
                player.body.xRot = pose == 2 ? .5F : 0;
                player.body.y = pose == 2 ? 3.2F : 0;
                player.rightLeg.xRot = pose == 0 ? .005F : pose == 1 ? .6F : -1.4F;
                player.leftLeg.xRot = pose < 2 ? -player.rightLeg.xRot : -.8F;
                player.rightLeg.yRot = player.rightLeg.zRot = .005F;
                player.leftLeg.yRot = player.leftLeg.zRot = -.005F;
                player.leftLeg.y = player.rightLeg.y = pose == 2 ? 12.2F : 12;
                player.leftLeg.z = player.rightLeg.z = pose == 2 ? 4 : 0;
                citizen.body.copyFrom(player.body);
                citizen.leftLeg.copyFrom(player.leftLeg);
                citizen.rightLeg.copyFrom(player.rightLeg);
                citizen.crouching = player.crouching;
                citizen.riding = player.riding;
                var expected = frame(bottom, player).skirtSlope().orElseThrow().forSlot(GarmentSlot.TOP);
                var actual = frame(bottom, citizen).skirtSlope().orElseThrow().forSlot(GarmentSlot.TOP);
                for (var point : List.of(new Vec3(-4.005F, 12, -2.25F), new Vec3(4.005F, 12, 2.25F),
                        new Vec3(0, 12, -2.25F), new Vec3(0, 14.004F, 2.25F))) {
                    var a = new Vector3f(); var b = new Vector3f();
                    float depth = Math.max(0, 14.004F - point.y());
                    expected.shift(point, depth, a);
                    actual.shift(point, depth, b);
                    assertTrue(Float.isFinite(a.x) && Float.isFinite(a.y) && Float.isFinite(a.z));
                    assertEquals(a, b, profile + "/" + family + "/" + pose);
                }
            }
        }
    }

    @Test
    void waistConformLeavesTheOriginalAssetsAndUpperLayerOrderingIntact() throws Exception {
        var upper = DualEnvelopeDeformerTest.part("t_shirt/torso");
        var shell = upper.elements().get(0);
        var pants = pants("denim_pants");
        var top = new ResolvedGarment(null, null, List.of(new ResolvedPart("torso", upper, null)));
        var frame = new ApparelRenderFrame(slot -> Optional.ofNullable(slot == GarmentSlot.TOP ? top
                : slot == GarmentSlot.BOTTOM ? pants : null), DualEnvelopeDeformerTest.player());
        assertSame(top, frame.garment(GarmentSlot.TOP).orElseThrow());
        assertSame(upper, top.parts().get(0).model());
        assertEquals(4.005F, shell.to().x());
        assertEquals(2.25F, shell.to().z());
        var slope = frame.skirtSlope().orElseThrow();
        var topPoint = new Vector3f(); var outerPoint = new Vector3f();
        slope.forSlot(GarmentSlot.TOP).shift(new Vec3(4.005F, 12, 2.25F), 2.004F, topPoint);
        slope.forSlot(GarmentSlot.OUTER).shift(new Vec3(4.01F, 12, 2.5F), 2.004F, outerPoint);
        assertTrue(outerPoint.x > topPoint.x + .024F);
        assertTrue(outerPoint.z > topPoint.z + .024F);
        var anchor = new Vec3(4.005F, 14.004F, 2.25F);
        slope.forSlot(GarmentSlot.TOP).shift(anchor, 0, topPoint);
        assertEquals(new Vector3f(anchor.x(), anchor.y(), anchor.z()), topPoint);
    }

    @Test
    void tuckedPartsUnrelatedSlotsAndAbsentBottomsDoNotConform() throws Exception {
        var player = DualEnvelopeDeformerTest.player();
        assertTrue(new ApparelRenderFrame(slot -> Optional.empty(), player).skirtSlope().isEmpty());
        var torsoOnly = new ResolvedGarment(null, null, List.of(new ResolvedPart("torso",
                DualEnvelopeDeformerTest.part("denim_pants/torso"), null)));
        assertTrue(GarmentHemGeometry.bottomGeometry(torsoOnly).isEmpty());
        var upper = DualEnvelopeDeformerTest.part("t_shirt/torso");
        var slope = frame(pants("denim_pants"), player).skirtSlope().orElseThrow();
        for (var semantic : List.of("tucked_torso", "tucked_torso_opened", "bust", "left_sleeve")) {
            assertFalse(upper.hemGeometry().applies(semantic, GarmentSlot.TOP, slope));
        }
        for (var slot : List.of(GarmentSlot.INNER_TOP, GarmentSlot.BOTTOM, GarmentSlot.LEGWEAR)) {
            assertFalse(upper.hemGeometry().applies("torso", slot, slope));
        }
        assertTrue(GarmentHemGeometry.bottomGeometry(new ResolvedGarment(null, null, List.of())).isEmpty());
    }
}
