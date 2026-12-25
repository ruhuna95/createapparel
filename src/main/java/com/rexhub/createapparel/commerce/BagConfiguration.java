package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.init.ModItems;
import com.rexhub.createapparel.network.ModNetwork;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "createapparel")
public final class BagConfiguration {
    private BagConfiguration() {}

    private static boolean machine(Object target) {
        return target instanceof ShoppingBags.Bagger || target instanceof ShoppingBags.ReBagger;
    }

    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getItemStack().is(ModItems.SMART_PHONE.get())) return;
        var entity = event.getLevel().getBlockEntity(event.getPos());
        if (entity == null || !machine(entity)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer player)
            ModNetwork.openBags(player, new Open(event.getPos(), BagSettings.load(entity.getPersistentData())));
    }

    public record Open(BlockPos pos, BagSettings settings) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeBlockPos(pos);
            buffer.writeByte(settings.size()).writeByte(settings.color()).writeByte(settings.rare());
        }
        public static Open decode(FriendlyByteBuf buffer) {
            return new Open(buffer.readBlockPos(), new BagSettings(buffer.readByte(), buffer.readByte(), buffer.readByte()));
        }
    }

    public record Save(Open data) {
        public void handle(ServerPlayer player) {
            var settings = data.settings();
            if (!settings.valid()
                    || player.isSpectator() || !player.isHolding(ModItems.SMART_PHONE.get())
                    || !player.canReach(data.pos(), 0) || !Offer.loaded(player.serverLevel(), data.pos())) return;
            if (player.level().getBlockEntity(data.pos()) instanceof PackagerBlockEntity be && machine(be)) {
                settings.save(be.getPersistentData());
                be.notifyUpdate();
            }
        }
    }
}
