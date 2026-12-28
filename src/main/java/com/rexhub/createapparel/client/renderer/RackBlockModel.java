package com.rexhub.createapparel.client.renderer;

import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.garment.HangerType;
import com.rexhub.createapparel.init.ModBlocks;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class RackBlockModel extends BakedModelWrapper<BakedModel> {
    private final List<BakedQuad> frame;
    private final List<BakedQuad> hangers;
    private final List<BakedQuad> assembled;

    public static void bake(Map<net.minecraft.client.resources.model.ModelResourceLocation, BakedModel> models) {
        for (var block : List.of(ModBlocks.CLOTHING_RACK.get(), ModBlocks.CLIP_CLOTHING_RACK.get())) {
            var type = ((ClothingRackBlock) block).hangerType();
            var keyModel = type == HangerType.CLIP ? HangerDisplay.CLIP_MODEL : HangerDisplay.MODEL;
            var source = models.getOrDefault(net.minecraft.client.resources.model.ModelResourceLocation.standalone(keyModel), models.get(ModelBakery.MISSING_MODEL_LOCATION));
            for (var state : block.getStateDefinition().getPossibleStates()) {
                if (state.getValue(ClothingRackBlock.HALF) != DoubleBlockHalf.UPPER) continue;
                var key = BlockModelShaper.stateToModelLocation(state);
                models.computeIfPresent(key, (ignored, frame) -> new RackBlockModel(frame, source, type, state));
            }
        }
    }

    private RackBlockModel(BakedModel original, BakedModel source, HangerType type, BlockState state) {
        super(original);
        var mount = state.getValue(ClothingRackBlock.MOUNT);
        var facing = state.getValue(ClothingRackBlock.FACING);
        var random = RandomSource.create(0);
        var slots = new ArrayList<BakedQuad>();
        for (int slot = 0; slot < 4; slot++) {
            if (!ClothingRackBlock.isSlotUsable(state, slot)) continue;
            var hanger = HangerBlockModel.rackModel(source, type, mount, slot, facing);
            slots.addAll(hanger.getQuads(null, null, random, ModelData.EMPTY, null));
        }
        hangers = List.copyOf(slots);
        frame = original.getQuads(state, null, random, ModelData.EMPTY, null);
        assembled = append(frame);
    }

    private List<BakedQuad> append(List<BakedQuad> base) {
        var combined = new ArrayList<BakedQuad>(base.size() + hangers.size());
        combined.addAll(base);
        combined.addAll(hangers);
        return List.copyOf(combined);
    }

    @Override
    @SuppressWarnings("deprecation")
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                                    ModelData data, @Nullable RenderType renderType) {
        var base = originalModel.getQuads(state, side, random, data, renderType);
        if (side != null || renderType != null && renderType != RenderType.solid()) return base;
        return base == frame ? assembled : append(base);
    }
}
