package com.rexhub.createapparel.release;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.citizen.route.CitizenActivityScheduler;
import com.rexhub.createapparel.commerce.Currency;
import com.rexhub.createapparel.commerce.Offer;
import com.rexhub.createapparel.commerce.SalesDisplay;
import com.rexhub.createapparel.commerce.ShopCheck;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.init.ModEntities;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.packagerLink.*;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.UUID;

import static com.rexhub.createapparel.release.ReleaseMigration.*;

final class MigratedShop {
    private static final BlockPos RACK = MACHINE.west(2).south(2);
    private static final BlockPos DISPLAY = MACHINE.west(3);
    private static boolean paid, opened;
    private MigratedShop() {}

    static boolean tick(ServerLevel level, String stage, int time) {
        boolean initial = stage.equals("upgrade");
        require(initial || stage.equals("restart"), "Invalid stage");
        if (time == 0 && initial) {
            verify(level, false, false);
            setup(level);
        }
        var link = (PackagerLinkBlockEntity) level.getBlockEntity(MACHINE.above());
        LogisticallyLinkedBehaviour.keepAlive(link.behaviour);
        if (time < 30) return false;
        var buyer = (Citizen) level.getEntity(BUYER);
        var ticker = (StockTickerBlockEntity) level.getBlockEntity(STATION);
        var machine = (PackagerBlockEntity) level.getBlockEntity(MACHINE);
        if (initial && time == 30) {
            require(ticker.getAccurateSummary().getCountOf(shirt()) == 2, "Stock Link");
            require(com.rexhub.createapparel.commerce.GarmentPrices.recommend(level, shirt()).isPresent(), "Unpriced stock");
            register(level, ticker, 4, RACK);
            register(level, ticker, 5, DISPLAY);
            var coin = new ItemStack(Currency.current().baseItem());
            var rack = (ClothingRackBlockEntity) level.getBlockEntity(RACK);
            rack.display().price(level.registryAccess(), 0, coin, 1);
            rack.sync();
            var model = model(level);
            model.mannequinState().display().price(level.registryAccess(), GarmentSlot.TOP.ordinal(), coin, 1);
            model.syncState();
            var sale = offers(level, ticker);
            buyer.setNoAi(false);
            buyer.wallet().currency(Currency.current());
            buyer.wallet().set(100);
            buyer.intents().cancel();
            buyer.citizenState().fashion().cooldown(0);
            buyer.getRandom().setSeed(86);
            CitizenActivityScheduler.get(level).forceActive(buyer, CitizenActivityScheduler.Reason.INTERACTION, 800);
            require(buyer.shopping().choose(sale.source(), sale.goods().get(0).stack, GarmentSlot.TOP),
                    "Choose registered rack " + buyer.shopping().status());
            return false;
        }
        if (initial) {
            if (buyer.shopping().paid() && PackageItem.isPackage(machine.heldBox)) paid = true;
            if (PackageItem.isPackage(buyer.shoppingVisual().item())) opened = true;
            if (!buyer.shopping().idle()) return false;
            require(paid && opened, "Missing dispatch or pickup " + buyer.shopping().status());
            buyer.setNoAi(true);
        }
        verify(level, false, true);
        var source = offers(level, ticker).source();
        require(source.equals(buyer.citizenState().fashion().purchasedRegister(GarmentSlot.TOP)), "Receipt");
        require(buyer.shopping().idle() && buyer.wallet().balance() == 99 && machine.heldBox.isEmpty()
                && buyer.shoppingVisual().item().isEmpty(), "Buyer state");
        var payments = ticker.getReceivedPaymentsHandler();
        for (int i = 0; i < payments.getSlots(); i++) {
            var item = payments.getStackInSlot(i);
            require(i == 0 ? item.is(Currency.current().baseItem()) && item.getCount() == 1 : item.isEmpty(), "Payment " + i);
        }
        LogUtils.getLogger().info("MIGRATION_SALE wallet=99 payment=1 receipt={} mannequin={} stage={}",
                source, Offer.from(model(level)).get(0).source(), stage);
        return true;
    }

    private static void setup(ServerLevel level) {
        level.setBlockAndUpdate(MACHINE, AllBlocks.PACKAGER.getDefaultState().setValue(PackagerBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(MACHINE.above(), AllBlocks.STOCK_LINK.getDefaultState().setValue(PackagerLinkBlock.FACE, AttachFace.FLOOR));
        var link = (PackagerLinkBlockEntity) level.getBlockEntity(MACHINE.above());
        level.setBlockAndUpdate(STATION, AllBlocks.STOCK_TICKER.getDefaultState());
        var ticker = (StockTickerBlockEntity) level.getBlockEntity(STATION);
        ticker.behaviour.freqId = link.behaviour.freqId;
        ticker.setChanged();
        var seat = STATION.south();
        level.setBlockAndUpdate(seat, AllBlocks.SEATS.get(DyeColor.WHITE).getDefaultState());
        var keeper = ModEntities.CITIZEN.get().create(level);
        keeper.moveTo(Vec3.atBottomCenterOf(seat));
        keeper.setPersistenceRequired();
        require(level.addFreshEntity(keeper), "Stock Keeper");
        SeatBlock.sitDown(level, seat, keeper);
    }

    private static void register(ServerLevel level, StockTickerBlockEntity ticker, int slot, BlockPos target) {
        var player = FakePlayerFactory.get(level, new GameProfile(new UUID(259, 13), "ShopOwner"));
        player.setPos(Vec3.atBottomCenterOf(STATION.north()));
        var chest = (ChestBlockEntity) level.getBlockEntity(STOCK);
        var item = chest.removeItem(slot, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        var order = PackageOrderWithCrafts.simple(List.of(new BigItemStack(shirt(), 1)));
        var result = SalesDisplay.register(player, ticker, order, "");
        require(result == ShopCheck.OK, "Register " + result);
        player.setPos(Vec3.atBottomCenterOf(target.west(2)));
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(target), Direction.UP, target.below(), false);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        require(item.getItem().useOn(context).consumesAction() && item.isEmpty(), "Place registered display " + target);
    }

    private static Mannequin model(ServerLevel level) {
        return level.getEntitiesOfClass(Mannequin.class, new AABB(DISPLAY)).get(0);
    }

    private static Offer offers(ServerLevel level, StockTickerBlockEntity ticker) {
        var rack = Offer.at(level, RACK);
        var model = Offer.from(model(level));
        require(rack.size() == 1 && model.size() == 1 && Offer.nearby(level, Vec3.atCenterOf(MACHINE), 12).size() == 2,
                "Registration count");
        for (var offer : List.of(rack.get(0), model.get(0)))
            require(offer.amount() == 1 && offer.payment().is(Currency.current().baseItem())
                    && offer.station(level).orElseThrow() == ticker && offer.stocked(level)
                    && offer.goods().size() == 1 && ItemStack.matches(offer.goods().get(0).stack, shirt()), "Listing " + offer);
        return rack.get(0);
    }
}
