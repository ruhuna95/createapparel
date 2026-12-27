package com.rexhub.createapparel.client.advertisement;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.chunks.ChunkPersistenceChecks;
import com.rexhub.createapparel.client.mirror.ChunkViewChecks;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.init.ModEntities;
import com.rexhub.createapparel.init.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class ChunkWorldChecks {
    private static final BlockPos BASE = new BlockPos(8, -61, 8);
    private static final BlockPos BARREL = BASE.offset(-2, 1, 2);
    private static final UUID ID = new UUID(712, 47);
    private static CompletableFuture<Void> task;
    private enum Step { REJOIN, NEIGHBOR, AWAY, RETURN, DONE }
    private static Step step = Step.REJOIN;
    private static int ticks;

    private ChunkWorldChecks() { }

    static void prepare(Minecraft mc) {
        var server = Objects.requireNonNull(mc.getSingleplayerServer());
        task = server.submit(() -> {
            var level = server.overworld();
            level.setBlockAndUpdate(BASE, Blocks.DIAMOND_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(BARREL, Blocks.BARREL.defaultBlockState());
            ((BarrelBlockEntity) level.getBlockEntity(BARREL)).setItem(0, new ItemStack(Items.EMERALD, 17));
            ChunkPersistenceChecks.place(level, BASE);
            var citizen = Objects.requireNonNull(ModEntities.CITIZEN.get().create(level));
            citizen.setUUID(ID);
            citizen.setNoAi(true);
            citizen.setPersistenceRequired();
            citizen.moveTo(8.5, -60, 11.5, 180, 0);
            citizen.citizenState().loadout().setStackInSlot(GarmentSlot.TOP.ordinal(), new ItemStack(ModItems.SHIRT_LONGSLEEVES.get()));
            if (!level.addFreshEntity(citizen)) throw new AssertionError("Citizen creation");
            var player = level.players().get(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SMART_PHONE.get()));
            player.teleportTo(level, 8.5, -60, 6.5, 0, 0);
        });
    }

    static boolean ready(Minecraft mc) throws ReflectiveOperationException {
        if (!task.isDone()) return false;
        task.join();
        if (++ticks < 60) return false;
        try {
            if (!mc.level.getBlockState(BASE).is(Blocks.DIAMOND_BLOCK)
                    || !(mc.level.getBlockEntity(BARREL) instanceof BarrelBlockEntity)
                    || mc.level.getEntitiesOfClass(Citizen.class, mc.player.getBoundingBox().inflate(16),
                    citizen -> ID.equals(citizen.getUUID())).size() != 1) throw new AssertionError("Client fixture");
            ChunkViewChecks.verify(mc);
        } catch (AssertionError pending) {
            if (ticks > 300) throw pending;
            return false;
        }
        ticks = 0;
        return true;
    }

    static boolean afterReconnect(Minecraft mc) throws ReflectiveOperationException {
        var server = Objects.requireNonNull(mc.getSingleplayerServer());
        if (!task.isDone()) return false;
        task.join();
        switch (step) {
            case REJOIN -> {
                if (!ready(mc)) return false;
                task = server.submit(() -> {
                    var level = server.overworld();
                    verifySaved(level);
                    level.players().get(0).teleportTo(level, 24.5, -60, 6.5, 0, 0);
                });
                step = Step.NEIGHBOR;
            }
            case NEIGHBOR -> {
                if (mc.player.getX() < 24 || ++ticks < 40) return false;
                if (!ChunkViewChecks.sawUnload()) throw new AssertionError("No client chunk unload");
                ticks = 0;
                task = server.submit(() -> {
                    var level = server.overworld();
                    level.players().get(0).teleportTo(level, 392.5, -60, 6.5, 0, 0);
                });
                step = Step.AWAY;
            }
            case AWAY -> {
                var chunks = mc.level.getChunkSource();
                if (chunks.hasChunk(0, 0) || !chunks.hasChunk(24, 0) || mc.player.getX() < 300 || ++ticks < 20) return false;
                ticks = 0;
                LogUtils.getLogger().info("CHUNK_AWAY_OK");
                task = server.submit(() -> {
                    var level = server.overworld();
                    level.players().get(0).teleportTo(level, 8.5, -60, 6.5, 0, 0);
                });
                step = Step.RETURN;
            }
            case RETURN -> {
                if (!ready(mc)) return false;
                task = server.submit(() -> verifySaved(server.overworld()));
                step = Step.DONE;
            }
            case DONE -> { return true; }
        }
        return false;
    }

    private static void verifySaved(ServerLevel level) {
        ChunkPersistenceChecks.verify();
        if (!level.getBlockState(BASE).is(Blocks.DIAMOND_BLOCK)
                || !(level.getBlockEntity(BARREL) instanceof BarrelBlockEntity barrel)
                || !barrel.getItem(0).is(Items.EMERALD) || barrel.getItem(0).getCount() != 17
                || !(level.getEntity(ID) instanceof Citizen citizen)
                || !citizen.citizenState().loadout().getStack(GarmentSlot.TOP).is(ModItems.SHIRT_LONGSLEEVES.get()))
            throw new AssertionError("Saved fixture");
        LogUtils.getLogger().info("CHUNK_FIXTURE_OK block barrel emeralds=17 citizen={} shirt", ID);
    }
}
