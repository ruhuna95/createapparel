package com.rexhub.createapparel.client.garment;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets.GarmentPartModel;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.model.HumanoidModel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

public final class ApparelRenderFrame {
    private final HumanoidRenderPose pose;
    private final Map<GarmentSlot, ResolvedGarment> garments;
    private final Map<GarmentPartModel, DualEnvelopeDeformer.Pose> envelopes;

    private record Layer(GarmentPartModel model, DualEnvelopeDeformer.Prepared geometry,
                         float clearance, boolean outer) {}

    public static final class Equipment {
        private final Map<GarmentSlot, ResolvedGarment> garments = new EnumMap<>(GarmentSlot.class);
        private final List<Layer> layers = new ArrayList<>();
        private final Optional<DualEnvelopeDeformer.Prepared> bottom;
        private final LegEnvelopeGeometry.Input legs = new LegEnvelopeGeometry.Input();
        private int lastLod;
        private Map<GarmentPartModel, DualEnvelopeDeformer.Pose> last;
        private Optional<GarmentHemGeometry.Slope> slope = Optional.empty();

        public Equipment(Function<GarmentSlot, Optional<ResolvedGarment>> resolver) {
            for (var slot : GarmentSlot.values()) {
                var garment = resolver.apply(slot).orElse(null);
                if (garment == null) continue;
                garments.put(slot, garment);
                boolean outer = slot == GarmentSlot.OUTER || slot == GarmentSlot.COAT;
                for (var part : garment.parts()) {
                    part.model().legEnvelope().ifPresent(motion -> layers.add(new Layer(part.model(),
                            motion.geometry(), motion.clearance() + (outer ? LegEnvelopeGeometry.layerClearance(slot) : 0), outer)));
                }
            }
            bottom = Optional.ofNullable(garments.get(GarmentSlot.BOTTOM)).flatMap(GarmentHemGeometry::bottomGeometry);
        }
    }
    private final Optional<GarmentHemGeometry.Slope> skirtSlope;

    public ApparelRenderFrame(Function<GarmentSlot, Optional<ResolvedGarment>> resolver, HumanoidModel<?> player) {
        this(resolver, player, 0);
    }

    public ApparelRenderFrame(Function<GarmentSlot, Optional<ResolvedGarment>> resolver, HumanoidModel<?> player, int lod) {
        this(resolver, null, player, lod);
    }

    public ApparelRenderFrame(Equipment equipment, HumanoidModel<?> player, int lod) {
        this(null, equipment, player, lod);
    }

    private ApparelRenderFrame(@javax.annotation.Nullable Function<GarmentSlot, Optional<ResolvedGarment>> resolver,
                               @javax.annotation.Nullable Equipment equipment, HumanoidModel<?> player, int lod) {
        pose = new HumanoidRenderPose(player);
        if (equipment != null) {
            garments = equipment.garments;
            if (equipment.layers.isEmpty() && equipment.bottom.isEmpty()) {
                envelopes = Map.of();
                skirtSlope = Optional.empty();
                return;
            }
            if (equipment.last != null && equipment.lastLod == lod && equipment.legs.matches(pose.legs())) {
                envelopes = equipment.last;
                skirtSlope = equipment.slope;
                return;
            }
            envelopes = new IdentityHashMap<>(equipment.layers.size());
            for (var layer : equipment.layers) {
                if (!envelopes.containsKey(layer.model)) envelopes.put(layer.model,
                        new DualEnvelopeDeformer.Pose(layer.geometry, pose.legs(), layer.clearance,
                                pose.legs().seated() || !layer.outer, lod));
            }
        } else {
            java.util.Objects.requireNonNull(resolver);
            garments = new EnumMap<>(GarmentSlot.class);
            envelopes = new IdentityHashMap<>();
            for (GarmentSlot slot : GarmentSlot.values()) {
                resolver.apply(slot).ifPresent(garment -> {
                    garments.put(slot, garment);
                    for (var part : garment.parts()) {
                        part.model().legEnvelope().ifPresent(motion -> envelopes.computeIfAbsent(part.model(),
                                ignored -> new DualEnvelopeDeformer.Pose(motion.geometry(), pose.legs(),
                                        motion.clearance() + (slot == GarmentSlot.OUTER || slot == GarmentSlot.COAT
                                                ? LegEnvelopeGeometry.layerClearance(slot) : 0),
                                        pose.legs().seated() || slot != GarmentSlot.OUTER && slot != GarmentSlot.COAT, lod)));
                    }
                });
            }
        }
        Optional<GarmentHemGeometry.Slope> bottomSlope = envelopeSlope(GarmentSlot.BOTTOM).or(() ->
                garment(GarmentSlot.BOTTOM).flatMap(bottom -> (equipment == null ? GarmentHemGeometry.bottomGeometry(bottom) : equipment.bottom)
                        .map(geometry -> GarmentHemGeometry.dualSlope(new DualEnvelopeDeformer.Pose(geometry,
                                new LegEnvelopeGeometry(pose.legs(), bottom), 0, pose.legs().usesLegTop())))));
        bottomSlope.ifPresent(slope -> garment(GarmentSlot.TOP).ifPresent(garment -> {
            for (var part : garment.parts()) {
                var envelope = envelopes.get(part.model());
                if (envelope != null) envelope.enclose(slope.envelope(), LegEnvelopeGeometry.layerClearance(GarmentSlot.TOP));
            }
        }));
        var innerSlope = envelopeSlope(GarmentSlot.TOP).or(() -> bottomSlope);
        innerSlope.ifPresent(slope -> garment(GarmentSlot.OUTER).ifPresent(garment -> {
            for (var part : garment.parts()) {
                var envelope = envelopes.get(part.model());
                if (envelope != null) envelope.enclose(slope.envelope(), LegEnvelopeGeometry.layerClearance(GarmentSlot.OUTER));
            }
        }));
        Optional<GarmentHemGeometry.Slope> coatInner = envelopeSlope(GarmentSlot.OUTER).or(() -> innerSlope);
        coatInner.ifPresent(slope -> garment(GarmentSlot.COAT).ifPresent(garment -> {
            for (var part : garment.parts()) {
                var envelope = envelopes.get(part.model());
                if (envelope != null) envelope.enclose(slope.envelope(), LegEnvelopeGeometry.layerClearance(GarmentSlot.COAT));
            }
        }));
        var cover = firstEnvelope(GarmentSlot.COAT);
        skirtSlope = cover.map(coat -> innerSlope.orElseGet(() -> GarmentHemGeometry.dualSlope(coat))
                .underCoat(coat)).or(() -> innerSlope);
        if (equipment != null) {
            equipment.legs.set(pose.legs());
            equipment.lastLod = lod;
            equipment.last = envelopes;
            equipment.slope = skirtSlope;
        }
    }

    private Optional<GarmentHemGeometry.Slope> envelopeSlope(GarmentSlot slot) {
        return firstEnvelope(slot).map(GarmentHemGeometry::dualSlope);
    }

    private Optional<DualEnvelopeDeformer.Pose> firstEnvelope(GarmentSlot slot) {
        var garment = garments.get(slot);
        if (garment != null) {
            for (var part : garment.parts()) {
                var envelope = envelopes.get(part.model());
                if (envelope != null) return Optional.of(envelope);
            }
        }
        return Optional.empty();
    }

    public HumanoidRenderPose pose() {
        return pose;
    }

    public Optional<DualEnvelopeDeformer.Pose> envelope(GarmentPartModel part) {
        return Optional.ofNullable(envelopes.get(part));
    }
    public Optional<ResolvedGarment> garment(GarmentSlot slot) {
        return Optional.ofNullable(garments.get(slot));
    }

    public Optional<GarmentHemGeometry.Slope> skirtSlope() {
        return skirtSlope;
    }
}
