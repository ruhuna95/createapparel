package com.rexhub.createapparel.chunks;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.block.entity.CitizenGaugeBlockEntity;
import com.rexhub.createapparel.init.ModBlocks;
import com.rexhub.createapparel.init.ModMirrors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.atomic.AtomicInteger;

@Mod.EventBusSubscriber(modid = CreateApparel.MOD_ID)
public final class ChunkPersistenceChecks {
    private static final String MARK = "ApparelTestChunk";
    private static final AtomicInteger proto = new AtomicInteger();
    private static final AtomicInteger full = new AtomicInteger();
    private static final AtomicInteger invalid = new AtomicInteger();

    private ChunkPersistenceChecks() { }

    public static void place(ServerLevel level, BlockPos base) {
        var pos = base.offset(-3, 1, 4);
        level.setBlockAndUpdate(pos.south(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, ModBlocks.CITIZEN_GAUGE.get().defaultBlockState());
        ((CitizenGaugeBlockEntity) level.getBlockEntity(pos)).initialize(base.offset(28, 1, 0));
        level.setBlockAndUpdate(base.offset(2, 2, 5), ModMirrors.MIRROR_BLOCK.get().defaultBlockState());
    }

    @SubscribeEvent
    public static void save(ChunkDataEvent.Save event) {
        if (!Boolean.getBoolean("apparel.multiplayer.server") && !Boolean.getBoolean("apparel.chunkChecks")) return;
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            event.getData().putLong(MARK, event.getChunk().getPos().toLong());
            event.getData().putString(MARK + "Status", event.getData().getString("Status"));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void read(ChunkDataEvent.Load event) {
        var tag = event.getData();
        if (!tag.contains(MARK)) return;
        if (tag.getLong(MARK) != event.getChunk().getPos().toLong()
                || ChunkStatus.byName(tag.getString(MARK + "Status")) != event.getChunk().getStatus()) {
            invalid.incrementAndGet();
        } else if (event.getStatus() == ChunkStatus.ChunkType.LEVELCHUNK && event.getLevel() instanceof ServerLevel) {
            full.incrementAndGet();
        } else if (event.getLevel() == null && event.getChunk() instanceof ProtoChunk) {
            proto.incrementAndGet();
        } else invalid.incrementAndGet();
    }

    public static void verify() {
        LogUtils.getLogger().info("CHUNK_RESTORE protoNullLevel={} full={} invalid={}", proto, full, invalid);
        if (proto.get() == 0 || full.get() == 0 || invalid.get() != 0) throw new AssertionError("Chunk restore");
    }
}
