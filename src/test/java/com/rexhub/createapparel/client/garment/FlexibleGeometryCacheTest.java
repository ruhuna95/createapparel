package com.rexhub.createapparel.client.garment;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedPart;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class FlexibleGeometryCacheTest {
    private static ApparelRenderFrame frame(HumanoidModel<?> player, ResolvedGarment bottom, int lod) {
        return new ApparelRenderFrame(slot -> slot == GarmentSlot.BOTTOM ? Optional.of(bottom) : Optional.empty(),
                player, lod);
    }

    @Test
    void onlyLocalShapeInputsInvalidateHem() throws Exception {
        var player = DualEnvelopeDeformerTest.player();
        var bottom = new ResolvedGarment(null, null, List.of(new ResolvedPart("torso",
                DualEnvelopeDeformerTest.part("a_line_skirt/torso"), null)));
        var top = new ResolvedPart("torso", DualEnvelopeDeformerTest.part("t_shirt/torso"), null);
        var frame = frame(player, bottom, 0);
        var slope = frame.skirtSlope().orElseThrow().forSlot(GarmentSlot.TOP);
        var quads = top.model().hemGeometry().quads(slope);
        var mesh = new FlexibleGeometryCache.Mesh(quads, top.model().textureWidth(), top.model().textureHeight());
        assertTrue(mesh.positionCount() < mesh.indices.length);
        for (int i = 0; i < mesh.indices.length; i++) {
            var tex = quads.get(i / 4).uv().get(i % 4);
            assertEquals(tex.u() / top.model().textureWidth(), mesh.uv[i * 2]);
            assertEquals(tex.v() / top.model().textureHeight(), mesh.uv[i * 2 + 1]);
        }
        var entry = new FlexibleGeometryCache.Entry(top, GarmentSlot.TOP, mesh.floats());
        entry.update(mesh, frame.pose(), slope, null, 0, 0, 0, new Vector3f());
        player.head.yRot = .9F;
        player.rightArm.xRot = .7F;
        var otherView = frame(player, bottom, 3);
        var same = otherView.skirtSlope().orElseThrow().forSlot(GarmentSlot.TOP);
        assertSame(quads, top.model().hemGeometry().quads(same));
        assertTrue(entry.matches(mesh, otherView.pose(), same, null, 0, 0, 0));
        assertFalse(entry.matches(new FlexibleGeometryCache.Mesh(quads, top.model().textureWidth(), top.model().textureHeight()), frame.pose(), slope, null, 0, 0, 0));
        assertFalse(entry.matches(mesh, frame.pose(), slope.forSlot(GarmentSlot.OUTER), null, 0, 0, 0));
        player.leftLeg.xRot = .5F;
        var moving = frame(player, bottom, 0);
        assertFalse(entry.matches(mesh, moving.pose(), slope, null, 0, 0, 0));
        entry.update(mesh, moving.pose(), moving.skirtSlope().orElseThrow().forSlot(GarmentSlot.TOP),
                null, 0, 0, 0, new Vector3f());
        player.leftLeg.xRot = Math.nextUp(.5F);
        assertFalse(entry.matches(mesh, frame(player, bottom, 0).pose(), slope, null, 0, 0, 0));
        player.leftLeg.xRot = player.rightLeg.xRot = -1.45F;
        player.riding = true;
        assertFalse(entry.matches(mesh, frame(player, bottom, 0).pose(), slope, null, 0, 0, 0));
    }

    @Test
    void crouchingChangesRearSlopeEvenWithoutTorsoCubes() {
        var mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0);
        mesh.getRoot().addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
        var player = new HumanoidModel<>(mesh.getRoot().bake(64, 64));
        var input = new LegEnvelopeGeometry.Input();
        player.rightLeg.xRot = .25F;
        var standing = new LegEnvelopeGeometry(player);
        input.set(standing);
        player.crouching = true;
        var crouching = new LegEnvelopeGeometry(player);
        assertFalse(crouching.hasBodyEdges());
        assertFalse(Float.isFinite(standing.crouchingRearSlope(0)));
        assertTrue(Float.isFinite(crouching.crouchingRearSlope(0)));
        assertFalse(input.matches(crouching));
        input.set(crouching);
        assertTrue(input.matches(crouching));
    }

    @Test
    void bendUsesItsTransformAndRestPivotButNotTheWorldPose() throws Exception {
        var sleeve = new ResolvedPart("left_sleeve", DualEnvelopeDeformerTest.part("denim_jacket/left_sleeve_slim"), null);
        var mesh = new FlexibleGeometryCache.Mesh(sleeve.model().hemGeometry().bendQuads(18),
                sleeve.model().textureWidth(), sleeve.model().textureHeight());
        var entry = new FlexibleGeometryCache.Entry(sleeve, GarmentSlot.OUTER, mesh.floats());
        var player = DualEnvelopeDeformerTest.player();
        var bend = new PartBend(0, 6, 0, 12, true, .6F, .8F);
        entry.update(mesh, new HumanoidRenderPose(player), null, bend, 0, 0, 0, new Vector3f());
        player.leftArm.xRot = -.25F;
        player.body.yRot = .8F;
        var pose = new HumanoidRenderPose(player);
        assertTrue(entry.matches(mesh, pose, null, new PartBend(0, 6, 0, 12, true, .6F, .8F), 0, 0, 0));
        assertFalse(entry.matches(mesh, pose, null, new PartBend(0, 6, 0, 12, true, .6F, .9F), 0, 0, 0));
        assertFalse(entry.matches(mesh, pose, null, new PartBend(0, 6, 0, 12, false, .6F, .8F), 0, 0, 0));
        assertFalse(entry.matches(mesh, pose, null, bend, 1, 0, 0));
        assertFalse(entry.matches(mesh, pose, null, null, 0, 0, 0));
    }
}
