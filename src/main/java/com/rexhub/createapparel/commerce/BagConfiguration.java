package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.init.ModItems;
import com.rexhub.createapparel.network.ModNetwork;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = "createapparel")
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

    public record Open(BlockPos pos, BagSettings settings) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createapparel", "bag_open"));
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Open> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.ofMember(Open::encode, Open::decode);
        @Override public Type<Open> type() { return TYPE; }

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeBlockPos(pos);
            buffer.writeByte(settings.size()).writeByte(settings.color()).writeByte(settings.rare());
        }
        public static Open decode(FriendlyByteBuf buffer) {
            return new Open(buffer.readBlockPos(), new BagSettings(buffer.readByte(), buffer.readByte(), buffer.readByte()));
        }
    }

    public record Save(Open data) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<Save> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createapparel", "bag_save"));
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Save> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.ofMember(Save::encode, Save::decode);
        @Override public Type<Save> type() { return TYPE; }
        public void encode(FriendlyByteBuf buffer) { data.encode(buffer); }
        public static Save decode(FriendlyByteBuf buffer) { return new Save(Open.decode(buffer)); }

        public void handle(ServerPlayer player) {
            var settings = data.settings();
            if (!settings.valid()
                    || player.isSpectator() || !player.isHolding(ModItems.SMART_PHONE.get())
                    || !player.canInteractWithBlock(data.pos(), 0) || !Offer.loaded(player.serverLevel(), data.pos())) return;
            if (player.level().getBlockEntity(data.pos()) instanceof PackagerBlockEntity be && machine(be)) {
                settings.save(be.getPersistentData());
                be.notifyUpdate();
            }
        }
    }
}
