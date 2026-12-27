package com.rexhub.createapparel.client.garment;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedPart;
import com.rexhub.createapparel.garment.GarmentSlot;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CitizenEquipmentTest {
    @Test
    void preparedLayersMatchFreshDeformationAcrossViewsAndPoses() throws Exception {
        var model = DualEnvelopeDeformerTest.player();
        var skirt = DualEnvelopeDeformerTest.part("a_line_skirt/torso");
        var coat = DualEnvelopeDeformerTest.part("coat/trench/torso_opened");
        var clothes = Map.of(
                GarmentSlot.BOTTOM, new ResolvedGarment(null, null, List.of(new ResolvedPart("torso", skirt, null))),
                GarmentSlot.COAT, new ResolvedGarment(null, null, List.of(new ResolvedPart("torso_opened", coat, null))));
        var equipment = new ApparelRenderFrame.Equipment(slot -> Optional.ofNullable(clothes.get(slot)));
        var initial = new ApparelRenderFrame(equipment, model, 0).envelope(coat).orElseThrow();
        model.head.xRot = .33F;
        model.leftArm.yRot = -.3F;
        assertSame(initial, new ApparelRenderFrame(equipment, model, 0).envelope(coat).orElseThrow());
        for (int lod : new int[]{2, 0, 1, 3, 0}) {
            for (float leg : new float[]{0, .5F, Math.nextUp(.5F), -1.4F, 0}) {
                model.riding = leg < -1;
                model.leftLeg.xRot = leg;
                model.rightLeg.xRot = model.riding ? leg : -leg;
                var current = new ApparelRenderFrame(equipment, model, lod);
                var fresh = new ApparelRenderFrame(slot -> Optional.ofNullable(clothes.get(slot)), model, lod);
                for (var part : List.of(skirt, coat)) {
                    var actual = current.envelope(part).orElseThrow();
                    var expected = fresh.envelope(part).orElseThrow();
                    assertSame(actual, new ApparelRenderFrame(equipment, model, lod).envelope(part).orElseThrow());
                    float[] a = new float[actual.mesh().positionCount() * 3];
                    float[] b = new float[expected.mesh().positionCount() * 3];
                    actual.positions(a, new Vector3f());
                    expected.positions(b, new Vector3f());
                    assertArrayEquals(b, a);
                }
            }
        }
    }
}
