package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.fashion.RetailLinkSession;
import com.rexhub.createapparel.init.ModItems;
import com.rexhub.createapparel.network.ModNetwork;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import java.util.List;

@net.neoforged.fml.common.EventBusSubscriber(modid = "createapparel")
public final class ShopInteraction {
    private ShopInteraction() {}

    @net.neoforged.bus.api.SubscribeEvent
    public static void configure(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || event.getEntity().isSpectator()
                || event.getEntity().isShiftKeyDown() || !SalesDisplay.equipment(event.getItemStack())
                || SalesDisplay.registered(event.getItemStack())
                || !(event.getLevel().getBlockEntity(event.getPos()) instanceof
                com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity ticker)) return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.canInteractWithBlock(event.getPos(), 0)) return;
        if (!ticker.behaviour.mayAdministrate(player)) {
            ShopCheck.DENIED.allowed(player);
            return;
        }
        com.simibubi.create.content.logistics.stockTicker.StockTickerInteractionHandler
                    .interactWithLogisticsManagerAt(player, player.level(), event.getPos());
    }

    public static boolean inReach(Player player, AABB bounds) {
        double reach = player.blockInteractionRange();
        return reach > 0 && bounds.distanceToSqr(player.getEyePosition()) <= reach * reach;
    }

    public static AABB rackBounds(BlockPos pos) {
        return new AABB(pos).expandTowards(0, 1, 0);
    }

    public static void use(ServerPlayer player, List<Offer> offers, boolean rack) {
        if (offers.isEmpty() || player.isSpectator()) return;
        var offer = offers.get(0);
        if (rack) {
            if (!inReach(player, rackBounds(offer.source().lastKnownPos()))) return;
        } else if (!(player.serverLevel().getEntity(offer.source().displayId()) instanceof Mannequin model)
                || !inReach(player, model.getBoundingBox())) return;
        var ticker = offer.station(player.serverLevel()).orElse(null);
        boolean admin = ticker != null && ticker.behaviour.mayAdministrate(player);
        if (admin && player.getMainHandItem().is(ModItems.SMART_PHONE.get())) {
            RetailLinkSession.start(player, InteractionHand.MAIN_HAND, offer.source());
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.createapparel.shop.linked"), true);
        } else if (rack && !player.isShiftKeyDown()) ShopList.change(player, offer, 1);
        else ModNetwork.openShop(player, new Open(offer.source().save(), admin, rack));
    }

    public record Open(CompoundTag source, boolean admin, boolean rack) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createapparel", "shop_open"));
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Open> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.ofMember(Open::encode, Open::decode);
        @Override public Type<Open> type() { return TYPE; }

        public void encode(FriendlyByteBuf buf) { buf.writeNbt(source); buf.writeBoolean(admin).writeBoolean(rack); }
        public static Open decode(FriendlyByteBuf buf) { return new Open(buf.readNbt(), buf.readBoolean(), buf.readBoolean()); }
    }

    public record Action(CompoundTag quote, int action, int index) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createapparel", "shop_action"));
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Action> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.ofMember(Action::encode, Action::decode);
        @Override public Type<Action> type() { return TYPE; }

        public static final int REMOVE_ONE = -1;
        public static final int ADD_ONE = 1;
        public static final int NEXT_POSE = 2;
        public static final int SET_FROM_HOTBAR = 3;
        public static final int ADJUST_AMOUNT = 4;
        public static final int SET_FROM_HAND = 5;
        public static final int SET_AMOUNT = 6;

        public void encode(FriendlyByteBuf buf) { buf.writeNbt(quote); buf.writeByte(action).writeByte(index); }
        public static Action decode(FriendlyByteBuf buf) { return new Action(buf.readNbt(), buf.readByte(), buf.readByte()); }
        public void handle(ServerPlayer player) {
            if (quote == null || player.isSpectator()) return;
            var ref = PurchasedRegisterRef.load(quote);
            var level = player.serverLevel();
            if (ref == null || !ref.dimension().equals(level.dimension().location()) || !Offer.loaded(level, ref.lastKnownPos())) return;
            var offer = ref.resolve(level);
            if (offer == null || !ShopList.quote(player.registryAccess(), offer).equals(quote)) {
                ShopCheck.STALE.allowed(player);
                return;
            }
            var entity = level.getEntity(ref.displayId());
            var mannequin = entity instanceof Mannequin model ? model : null;
            var rack = level.getBlockEntity(ref.lastKnownPos()) instanceof ClothingRackBlockEntity block ? block : null;
            if (mannequin == null && (rack == null || !rack.display().active())) return;
            if (!inReach(player, mannequin == null ? rackBounds(ref.lastKnownPos()) : mannequin.getBoundingBox())) return;
            if (action == ADD_ONE || action == REMOVE_ONE) {
                ShopList.change(player, offer, action);
                return;
            }
            if (!offer.station(level).map(ticker -> ticker.behaviour.mayAdministrate(player)).orElse(false)) return;
            if (action == NEXT_POSE && mannequin != null) {
                var form = mannequin.variant().form();
                var state = mannequin.mannequinState();
                var poses = form.poses();
                state.setPose(poses.get((poses.indexOf(state.pose()) + 1) % poses.size()), form);
                mannequin.syncState();
                return;
            }
            var display = mannequin == null ? rack.display() : mannequin.mannequinState().display();
            if (action == SET_FROM_HOTBAR && index >= 0 && index < 9) {
                ItemStack stack = player.getInventory().getItem(index);
                display.price(player.registryAccess(), ref.line(), stack, stack.getCount());
            } else if (action == ADJUST_AMOUNT && (index == 1 || index == -1))
                display.price(player.registryAccess(), ref.line(), offer.payment(), offer.amount() + index);
            else if (action == SET_FROM_HAND)
                display.price(player.registryAccess(), ref.line(), player.getMainHandItem(), Math.max(1, offer.amount()));
            else if (action == SET_AMOUNT && index >= 1 && index <= 100 && !offer.payment().isEmpty())
                display.price(player.registryAccess(), ref.line(), offer.payment(), index);
            else return;
            if (mannequin != null) mannequin.syncState();
            else rack.sync();
        }
    }
}
