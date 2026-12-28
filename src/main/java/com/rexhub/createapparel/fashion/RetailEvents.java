package com.rexhub.createapparel.fashion;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.init.ModItems;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = CreateApparel.MOD_ID)
public final class RetailEvents {
    private RetailEvents() { }
    @SubscribeEvent public static void leave(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof com.rexhub.createapparel.entity.Citizen citizen) citizen.fashionController().removed();
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) RetailLinkSession.clear(player);
    }
    @SubscribeEvent public static void loadChunk(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel server && event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)
            chunk.getBlockEntities().values().forEach(be -> FashionWorldIndex.get(server).update(be, true));
    }
    @SubscribeEvent public static void unloadChunk(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel server && event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)
            chunk.getBlockEntities().values().forEach(be -> FashionWorldIndex.get(server).update(be, false));
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) CitizenFashionController.unload(level);
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void death(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (event.getEntity() instanceof com.rexhub.createapparel.entity.Citizen citizen && !citizen.level().isClientSide)
            citizen.shopping().dying();
    }
}
