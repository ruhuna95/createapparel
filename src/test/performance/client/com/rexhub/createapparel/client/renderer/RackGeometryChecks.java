package com.rexhub.createapparel.client.renderer;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.garment.HangerType;
import com.rexhub.createapparel.init.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.client.model.data.ModelData;

import java.util.List;

public final class RackGeometryChecks {
    public static void cost(Minecraft mc, List<BlockPos> positions, java.util.Map<String,Object> result) {
        var builder = new BufferBuilder(4 * 1024 * 1024);
        var times = new long[15];
        var pose = new PoseStack();
        var random = RandomSource.create(0);
        var blocks = positions.stream().flatMap(p -> java.util.stream.Stream.of(p, p.above())).toList();
        for (int iteration = -5; iteration < times.length; iteration++) {
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            long start = System.nanoTime();
            for (var pos : blocks) {
                var state = mc.level.getBlockState(pos);
                pose.pushPose();
                pose.translate(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                mc.getBlockRenderer().renderBatched(state, pos, mc.level, pose, builder, true, random,
                        ModelData.EMPTY, RenderType.solid());
                pose.popPose();
            }
            if (iteration >= 0) times[iteration] = System.nanoTime() - start;
            var buffer = builder.end();
            result.put("rackBlockBytes", buffer.vertexBuffer().remaining());
            buffer.release();
        }
        result.put("rackBlockNs", times);
    }

    public static int compare(Minecraft mc, BlockPos upper) {
        var builder = new BufferBuilder(65536);
        int count = 0;
        for (var block : List.of(ModBlocks.CLOTHING_RACK.get(), ModBlocks.CLIP_CLOTHING_RACK.get())) {
            var type = ((ClothingRackBlock) block).hangerType();
            var model = mc.getModelManager().getModel(type == HangerType.CLIP ? HangerDisplay.CLIP_MODEL : HangerDisplay.MODEL);
            for (var state : block.getStateDefinition().getPossibleStates()) {
                if (state.getValue(ClothingRackBlock.HALF) != DoubleBlockHalf.UPPER) continue;
                var baked = mc.getBlockRenderer().getBlockModel(state);
                if (!(baked instanceof RackBlockModel)) throw new AssertionError("Unwrapped " + state);
                builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
                for (int slot = 0; slot < 4; slot++) {
                    if (ClothingRackBlock.isSlotUsable(state, slot))
                        emit(mc, upper, state, HangerBlockModel.rackModel(model, type,
                                state.getValue(ClothingRackBlock.MOUNT), slot, state.getValue(ClothingRackBlock.FACING)), builder);
                }
                var bare = builder.end();
                builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
                emit(mc, upper, state, baked, builder);
                var combined = builder.end();
                var actual = combined.vertexBuffer();
                var expected = bare.vertexBuffer();
                if (actual.remaining() <= expected.remaining() || !expected.hasRemaining())
                    throw new AssertionError("Missing hanger vertices " + state);
                actual.position(actual.limit() - expected.remaining());
                if (!actual.equals(expected)) throw new AssertionError("Vertex/light difference " + state);
                bare.release();
                combined.release();
                count++;
            }
        }
        return count;
    }

    private static void emit(Minecraft mc, BlockPos pos, BlockState state, BakedModel model, BufferBuilder builder) {
        mc.getBlockRenderer().getModelRenderer().tesselateBlock(mc.level, model, state, pos, new PoseStack(),
                builder, false, RandomSource.create(0), state.getSeed(pos), OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, RenderType.solid());
    }
}
