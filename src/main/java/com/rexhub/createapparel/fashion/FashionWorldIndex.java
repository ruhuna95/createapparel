package com.rexhub.createapparel.fashion;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class FashionWorldIndex {
    private static final Map<ServerLevel, FashionWorldIndex> LEVELS = new IdentityHashMap<>();
    private final Map<Long, Set<BlockPos>> displays = new HashMap<>();
    private final Map<Long, Set<BlockPos>> advertisements = new HashMap<>();
    private final ServerLevel level;
    private FashionWorldIndex(ServerLevel level) { this.level = level; }
    public static FashionWorldIndex get(ServerLevel level) { return LEVELS.computeIfAbsent(level, FashionWorldIndex::new); }
    public static void unload(ServerLevel level) { LEVELS.remove(level); }
    public void addAdvertisement(BlockPos pos) { advertisements.computeIfAbsent(cell(pos), ignored -> new HashSet<>()).add(pos.immutable()); }
    public void removeAdvertisement(BlockPos pos) { remove(advertisements, pos); }
    private static long cell(BlockPos pos) { return net.minecraft.world.level.ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4); }
    private static void remove(Map<Long, Set<BlockPos>> index, BlockPos pos) {
        var entries = index.get(cell(pos));
        if (entries != null) { entries.remove(pos); if (entries.isEmpty()) index.remove(cell(pos)); }
    }
    public List<BlockPos> advertisements(Vec3 point, int radius) { return nearby(advertisements, point, radius); }
    public List<BlockPos> displays(Vec3 point, int radius) { return nearby(displays, point, radius); }
    private final Map<Long, Set<BlockPos>> outputs = new HashMap<>();
    public List<BlockPos> outputs(Vec3 point, int radius) { return nearby(outputs, point, radius); }
    public void update(net.minecraft.world.level.block.entity.BlockEntity entity, boolean add) {
        Map<Long, Set<BlockPos>> index;
        if (entity instanceof com.simibubi.create.content.logistics.tableCloth.TableClothBlockEntity
                || entity instanceof com.rexhub.createapparel.block.entity.ClothingRackBlockEntity) index = displays;
        else if (entity instanceof com.simibubi.create.content.logistics.packager.PackagerBlockEntity
                || entity instanceof com.simibubi.create.content.logistics.depot.DepotBlockEntity) index = outputs;
        else return;
        var pos = entity.getBlockPos();
        if (add) index.computeIfAbsent(cell(pos), ignored -> new HashSet<>()).add(pos.immutable());
        else remove(index, pos);
    }
    private List<BlockPos> nearby(Map<Long, Set<BlockPos>> index, Vec3 point, int radius) {
        var center = BlockPos.containing(point); List<BlockPos> result = new ArrayList<>();
        for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
            for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                for (var pos : index.getOrDefault(net.minecraft.world.level.ChunkPos.asLong(x, z), Set.of())) {
                    if (level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4) && pos.distToCenterSqr(point) <= radius * radius) result.add(pos);
                    if (result.size() >= 64) return result;
                }
            }
        }
        return result;
    }
}
