package com.rexhub.createapparel.citizen.population;

import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.block.RackMountType;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.client.garment.HangerGarment;
import com.rexhub.createapparel.client.renderer.RackGeometryChecks;
import com.rexhub.createapparel.init.ModBlocks;
import com.rexhub.createapparel.init.ModItems;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.contraptions.mounted.MountedContraption;
import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.vehicle.Minecart;
import com.rexhub.createapparel.perf.Probe;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

final class RackChecks {
    private static final BlockPos FLOOR = new BlockPos(15, -60, 6);
    private static final BlockPos WALL = FLOOR.west(2);
    private static OrientedContraptionEntity moving;
    private static Minecart cart;
    private static CompletableFuture<Void> reload;
    private static Object model;
    private static HangerGarment old;
    private static int comparisons;
    private static double firstX;
    private static boolean disconnected, reconnected;

    private static final class MovingRack extends MountedContraption {
        MovingRack(ServerLevel level, ClothingRackBlockEntity rack) {
            anchor = rack.getBlockPos();
            bounds = new AABB(BlockPos.ZERO);
            for (var pos : new BlockPos[]{anchor, anchor.above()}) {
                var be = level.getBlockEntity(pos);
                var state = level.getBlockState(pos).setValue(ClothingRackBlock.LEFT_CONNECTED, false)
                        .setValue(ClothingRackBlock.RIGHT_CONNECTED, false);
                addBlock(level, pos, Pair.of(new StructureBlockInfo(pos, state,
                        be == null ? null : be.saveWithFullMetadata()), be));
            }
            startMoving(level);
        }
    }

    static void setup(ServerLevel level) {
        level.getServer().getPlayerList().getPlayers().get(0).connection.teleport(16, -60, 1, 0, 6);
        var rack = place(level, FLOOR, false, false);
        require(rack.insert(1, new ItemStack(ModItems.T_SHIRT.get()), false), "shirt");
        place(level, FLOOR.east(), true, false);
        Scene.place(level, WALL.above().south(), Blocks.STONE.defaultBlockState());
        place(level, WALL, true, true);
        Scene.place(level, FLOOR.west().above(), Blocks.SEA_LANTERN.defaultBlockState());
        for (int x = 13; x < 20; x++) for (int y = -60; y <= -58; y++)
            Fixtures.mirror(level, new BlockPos(x, y, 9));
        moving = OrientedContraptionEntity.create(level, new MovingRack(level, rack), Direction.NORTH);
        moving.setPos(18.5, -59.7, 6);
        cart = new Minecart(level, 18.5, -60, 6);
        cart.setNoGravity(true);
        require(level.addFreshEntity(cart) && level.addFreshEntity(moving) && moving.startRiding(cart, true), "moving rack");
    }

    private static ClothingRackBlockEntity place(ServerLevel level, BlockPos pos, boolean clip, boolean wall) {
        var state = (clip ? ModBlocks.CLIP_CLOTHING_RACK : ModBlocks.CLOTHING_RACK).get().defaultBlockState()
                .setValue(ClothingRackBlock.MOUNT, wall ? RackMountType.WALL : RackMountType.FLOOR);
        Scene.place(level, pos, state);
        Scene.place(level, pos.above(), state.setValue(ClothingRackBlock.HALF, DoubleBlockHalf.UPPER));
        var rack = (ClothingRackBlockEntity) level.getBlockEntity(pos);
        if (clip) require(rack.insert(1, new ItemStack(ModItems.DENIM_PANTS.get()), false), "clip");
        return rack;
    }

    static void step(ServerLevel level) {
        cart.setPos(18.5 + Math.sin(Scene.tick * .07) * .6, -60, 6);
        if (Scene.tick == 65) {
            var rack = (ClothingRackBlockEntity) level.getBlockEntity(FLOOR);
            level.setBlock(FLOOR.east(), Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(FLOOR.east().above(), Blocks.AIR.defaultBlockState(), 2);
            rack.refreshConnections();
            rack.inventory().extractItem(1, 1, false);
            require(rack.insert(1, new ItemStack(ModItems.PULLOVER_HOODIE.get()), false), "replace");
        }
        if (Scene.tick == 120) {
            place(level, FLOOR.east(), true, false);
            ((ClothingRackBlockEntity) level.getBlockEntity(FLOOR)).refreshConnections();
        }
    }

    static void client(Minecraft mc, int tick) {
        if (tick != 45 && tick != 95 && tick != 170 && tick != 235) return;
        var lower = mc.level.getBlockState(FLOOR);
        var upper = mc.level.getBlockState(FLOOR.above());
        require(upper == lower.setValue(ClothingRackBlock.HALF, DoubleBlockHalf.UPPER), "upper refresh");
        require(lower.getValue(ClothingRackBlock.LEFT_CONNECTED) == (tick != 95), "border connection "+tick);
        var rack = (ClothingRackBlockEntity) mc.level.getBlockEntity(FLOOR);
        require(rack.garment(1).is(tick == 45 ? ModItems.T_SHIRT.get() : ModItems.PULLOVER_HOODIE.get()), "replacement");
        require(mc.level.getBlockState(WALL.above()).getValue(ClothingRackBlock.WALL_ANCHORED), "wall");
        var entity = (OrientedContraptionEntity) mc.level.getEntity(moving.getId());
        require(entity != null, "missing moving rack");
        if (tick == 45) firstX = entity.getX();
        if (tick == 95) {
            disconnected = true;
            require(Math.abs(firstX - entity.getX()) > .05, "motion");
        }
        if (tick == 170) {
            reconnected = true;
            model = mc.getBlockRenderer().getBlockModel(upper);
            old = HangerGarment.prepare(rack.garment(1));
            require(old != null && old == HangerGarment.prepare(rack.garment(1)), "shared garment");
            comparisons = RackGeometryChecks.compare(mc, FLOOR.above());
            reload = mc.reloadResourcePacks();
        }
        if (tick == 235) {
            reload.join();
            require(model != mc.getBlockRenderer().getBlockModel(upper), "stale model");
            require(old != HangerGarment.prepare(rack.garment(1)), "stale garment");
            comparisons += RackGeometryChecks.compare(mc, FLOOR.above());
            var structure = entity.getContraption();
            var client = structure.getOrCreateClientContraptionLazy();
            require(!ContraptionEntityRenderer.getBuffer(structure, client.getRenderLevel(), RenderType.solid()).isEmpty(),
                    "empty moving mesh");
            require(client.renderedBlockEntityView.stream().anyMatch(be -> be instanceof ClothingRackBlockEntity r
                    && r.garment(1).is(ModItems.T_SHIRT.get())), "missing moving garment");
        }
    }

    static void finish(Map<String, Object> result) {
        require(disconnected && reconnected && comparisons > 0, "rack QA incomplete");
        require(Probe.movingRacks > 0, "no Create virtual renderer calls");
        result.put("movingRackDraws", Probe.movingRacks);
        result.put("rackVerifiedStates", comparisons);
        result.put("rackQA", "clip wall floor chunk-border replacement moving reload");
    }

    private static int verified;

    static void trade(ServerLevel level, int tick) {
        var rack = Fixtures.racks.get(0);
        var display = rack.display();
        if (tick == 70 || tick == 130) {
            var stock = (net.minecraft.world.level.block.entity.ChestBlockEntity)
                    level.getBlockEntity(new BlockPos(0, -60, -13));
            var current = display.offers(rack.getBlockPos()).get(0);
            require(current.stocked(level) == (tick == 70), "stock at " + tick);
            display.price(0, current.payment(), tick == 70 ? 7 : 2);
            stock.setItem(1, tick == 70 ? ItemStack.EMPTY : new ItemStack(ModItems.T_SHIRT.get()));
            rack.sync();
        }
        if (tick == 160) {
            display.read(new net.minecraft.nbt.CompoundTag());
            require(rack.insert(1, new ItemStack(ModItems.PULLOVER_HOODIE.get()), false), "manual after sale");
            rack.sync();
        }
        if (tick == 215) {
            rack.inventory().extractItem(1, 1, false);
            Fixtures.stores.get(0).register(java.util.List.of(), Fixtures.racks);
        }
    }

    static void quote(Minecraft mc, int elapsed) {
        if (elapsed != 100 && elapsed != 185 && elapsed != 245) return;
        var pos = Fixtures.racks.get(0).getBlockPos();
        var rack = (ClothingRackBlockEntity) mc.level.getBlockEntity(pos);
        if (elapsed != 185) {
            require(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                    && mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof ClothingRackBlock
                    && ClothingRackBlock.lowerPos(hit.getBlockPos(), mc.level.getBlockState(hit.getBlockPos())).equals(pos),
                    "sale selection " + elapsed);
        }
        if (elapsed == 185) {
            require(!rack.display().active() && rack.garment(1).is(ModItems.PULLOVER_HOODIE.get())
                    && rack.garment(2).isEmpty(), "sale removal");
        } else {
            var offer = rack.display().offers(pos).get(0);
            require(offer.amount() == (elapsed == 100 ? 7 : 1) && rack.garment(1).is(ModItems.T_SHIRT.get())
                    && rack.garment(2).is(ModItems.T_SHIRT.get()), "sale price");
        }
        verified++;
    }

    static int checkedSales() {
        require(verified == 3, "sale checks");
        return verified;
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
