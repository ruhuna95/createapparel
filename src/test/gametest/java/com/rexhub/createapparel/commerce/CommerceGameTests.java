package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.init.ModEntities;
import com.rexhub.createapparel.init.ModItems;
import com.rexhub.createapparel.init.ModBlocks;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.block.RackMountType;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import net.minecraft.world.phys.AABB;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.StockTickerInteractionHandler;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem;
import com.simibubi.create.content.logistics.tableCloth.TableClothBlock;
import com.simibubi.create.content.logistics.tableCloth.TableClothBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour;
import com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlock;
import com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlockEntity;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(CreateApparel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CommerceGameTests {
    @GameTest(template = "release_retail", batch = "commerce", timeoutTicks = 220)
    public static void citizenPaymentDispatchAndPickupUseOneRealOrder(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(5, 2, 5));
        level.setBlockAndUpdate(pos.north(), Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(pos.north());
        chest.setItem(0, new ItemStack(Items.SPIDER_EYE, 5));

        level.setBlockAndUpdate(pos, ShoppingBags.BAGGER.get().defaultBlockState().setValue(PackagerBlock.FACING, Direction.SOUTH));
        var machine = (ShoppingBags.Bagger) level.getBlockEntity(pos);
        level.setBlockAndUpdate(pos.above(), AllBlocks.STOCK_LINK.getDefaultState().setValue(PackagerLinkBlock.FACE, AttachFace.FLOOR));
        var link = (PackagerLinkBlockEntity) level.getBlockEntity(pos.above());
        var station = pos.east(2);
        level.setBlockAndUpdate(station, AllBlocks.STOCK_TICKER.getDefaultState());
        var ticker = (StockTickerBlockEntity) level.getBlockEntity(station);
        ticker.behaviour.freqId = link.behaviour.freqId;
        var buyer = ModEntities.CITIZEN.get().create(level);
        buyer.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        var currency = Currency.current();
        var coin = new ItemStack(currency.baseItem());
        helper.assertTrue(currency.value(coin, 1) == 1, "Base currency must be registered");
        var origin = new PurchasedRegisterRef(UUID.randomUUID(), link.behaviour.freqId, 0, level.dimension().location(), pos.west());
        var goods = new BigItemStack(new ItemStack(Items.SPIDER_EYE), 2);
        var offer = new Offer(origin, UUID.randomUUID(), station, "Store", List.of(goods), coin, 3);
        var payments = ticker.getReceivedPaymentsHandler();
        buyer.wallet().currency(currency);
        buyer.wallet().set(3);
        var restored = new Delivery();
        helper.onEachTick(() -> {
            if (helper.getTick() < 15) return;
            if (helper.getTick() > 15) {
                if (!restored.tick(buyer, buyer.shopping())) return;
                helper.assertTrue(restored.success() && machine.heldBox.isEmpty(), "Picked up exact order");
                helper.assertTrue(buyer.getMainHandItem().is(Items.STICK) && buyer.getActiveEffects().isEmpty(), "No food effect");
                helper.succeed();
                return;
            }
            helper.assertTrue(level.getBlockEntity(pos.north()) == chest, "Chest replaced");
            LogisticallyLinkedBehaviour.keepAlive(link.behaviour);
            for (int i = 0; i < payments.getSlots(); i++) payments.insertItem(i, new ItemStack(Items.DIRT, 64), false);
            var delivery = new Delivery();
            helper.assertTrue(!CitizenCheckout.order(buyer, offer, delivery), "Reject full payment storage");
            helper.assertTrue(buyer.wallet().balance() == 3 && chest.getItem(0).getCount() == 5, "No partial payment, wallet=" + buyer.wallet().balance() + " chest=" + chest.getItem(0) + " box=" + machine.heldBox);
            payments.extractItem(0, 64, false);
            helper.assertTrue(ticker.getAccurateSummary().getCountOf(goods.stack) == 5, "Stock Link sees chest");
            helper.assertTrue(CitizenCheckout.order(buyer, offer, delivery), "Accept exact balance");
            helper.assertTrue(buyer.wallet().balance() == 0 && payments.getStackInSlot(0).getCount() == 3, "Paid once");
            helper.assertTrue(chest.getItem(0).getCount() == 3 && machine.heldBox.getItem() instanceof ShoppingBags.Bag, "Packed two");
            helper.assertTrue(delivery.save().getBoolean("Confirmed"), "Dispatch confirmed");
            restored.load(delivery.save());
        });
    }

    @GameTest(template = "release_retail", batch = "commerce_player")
    public static void mixedTableAndRackCheckoutRechecksTheQuote(GameTestHelper helper) {
        runShop(helper, false);
    }

    @GameTest(template = "release_retail", batch = "commerce_ai", timeoutTicks = 400)
    public static void citizenVisitsTheDisplayPaysTheKeeperAndOpensTheBox(GameTestHelper helper) {
        runShop(helper, true);
    }

    private static void runShop(GameTestHelper helper, boolean autonomous) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(6, 3, 6));
        var station = pos.east(2);
        var seat = station.south();
        for (int x = -4; x <= 6; x++) for (int z = -3; z <= 6; z++)
            level.setBlockAndUpdate(pos.offset(x, -1, z), Blocks.STONE.defaultBlockState());
        var table = pos.west(2);
        var rack = table.south(2);
        var player = new ServerPlayer(level.getServer(), level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Shopper")) {
            @Override public void displayClientMessage(net.minecraft.network.chat.Component message, boolean actionBar) { }
        };
        player.setPos(station.getX(), station.getY(), station.getZ() - 1);
        var shirt = ModItems.T_SHIRT.get().getDefaultInstance();
        var coin = new ItemStack(Currency.current().baseItem());
        level.setBlockAndUpdate(pos.north(), Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(pos.north());
        chest.setItem(0, shirt.copy());
        chest.setItem(1, new ItemStack(Items.APPLE, 3));
        level.setBlockAndUpdate(pos, AllBlocks.PACKAGER.getDefaultState().setValue(PackagerBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(pos.above(), AllBlocks.STOCK_LINK.getDefaultState().setValue(PackagerLinkBlock.FACE, AttachFace.FLOOR));
        var link = (PackagerLinkBlockEntity) level.getBlockEntity(pos.above());
        level.setBlockAndUpdate(station, AllBlocks.STOCK_TICKER.getDefaultState());
        var ticker = (StockTickerBlockEntity) level.getBlockEntity(station);
        ticker.behaviour.freqId = link.behaviour.freqId;
        level.setBlockAndUpdate(seat, AllBlocks.SEATS.get(DyeColor.WHITE).getDefaultState());
        var keeper = ModEntities.CITIZEN.get().create(level);
        keeper.moveTo(seat.getX()+.5, seat.getY(), seat.getZ()+.5);
        level.addFreshEntity(keeper);
        SeatBlock.sitDown(level, seat, keeper);
        var buyer = ModEntities.CITIZEN.get().create(level);
        if (autonomous) {
            buyer.moveTo(table.getX() + .5, table.getY(), table.getZ() + 1.5);
            level.addFreshEntity(buyer);
            buyer.wallet().set(100);
            var scheduler = com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.get(level);
            scheduler.forceActive(buyer, com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.Reason.INTERACTION, 500);
            helper.onEachTick(() -> {
                if (helper.getTick() <= 16) return;
                if (!buyer.shopping().idle()) {
                    helper.assertTrue(helper.getTick() < 390, "Stuck at " + buyer.position() + " " + buyer.shopping().status());
                    return;
                }
                helper.assertTrue(buyer.wallet().balance() == 98 && chest.getItem(1).getCount() == 1,
                        "Single payment and shipment " + buyer.shopping().status());
                helper.assertTrue(ticker.getReceivedPaymentsHandler().getStackInSlot(0).getCount() == 2,
                        "Store received the displayed payment");
                helper.assertTrue(keeper.onCreateSeat() && buyer.getMainHandItem().isEmpty()
                        && ((com.simibubi.create.content.logistics.packager.PackagerBlockEntity) level.getBlockEntity(pos)).heldBox.isEmpty(),
                        "Seller stays seated and buyer finishes eating");
                buyer.discard();
                keeper.discard();
                helper.succeed();
            });
        }
        helper.runAfterDelay(16, () -> {
            helper.assertTrue(keeper.onCreateSeat() && station.equals(StockTickerInteractionHandler.getStockTickerPosition(keeper)),
                    "Citizen is a Create Stock Keeper");
            level.setBlockAndUpdate(table.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(table, AllBlocks.BRASS_TABLE_CLOTH.getDefaultState().setValue(TableClothBlock.HAS_BE, true));
            var cloth = (TableClothBlockEntity) level.getBlockEntity(table);
            cloth.owner = player.getUUID();
            cloth.requestData.encodedRequest = PackageOrderWithCrafts.simple(List.of(new BigItemStack(new ItemStack(Items.APPLE), 2)));
            cloth.requestData.targetOffset = station.subtract(table);
            cloth.priceTag.setFilter(coin.copy());
            cloth.priceTag.count = 2;
            if (autonomous) {
                helper.assertTrue(buyer.shopping().start(), "Start shopping " + buyer.shopping().status());
                return;
            }
            var item = new ItemStack(ModItems.CLOTHING_RACK.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, item);
            var order = PackageOrderWithCrafts.simple(List.of(new BigItemStack(shirt, 1)));
            helper.assertTrue(SalesDisplay.register(player, ticker, order, "") == ShopCheck.OK, "Register without taking the shirt");
            level.setBlockAndUpdate(rack.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(rack, ModBlocks.CLOTHING_RACK.get().defaultBlockState());
            var display = ((ClothingRackBlockEntity) level.getBlockEntity(rack)).display();
            var lower = level.getBlockState(rack);
            var upper = lower.setValue(ClothingRackBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER);
            var collision = lower.getCollisionShape(level, rack);
            var normal = lower.getShape(level, rack).toAabbs();
            var normalUpper = upper.getShape(level, rack.above()).toAabbs();
            display.place(level, UUID.randomUUID(), item);
            var sale = lower.getShape(level, rack).toAabbs();
            var saleUpper = upper.getShape(level, rack.above()).toAabbs();
            var area = new AABB(.25, .5, .0625, .75, 1.625, .9375);
            helper.assertTrue(sale.size() == normal.size() + 1 && sale.containsAll(normal) && sale.contains(area)
                    && saleUpper.size() == normalUpper.size() + 1 && saleUpper.containsAll(normalUpper)
                    && saleUpper.contains(area.move(0, -1, 0)), "Preserve frame and add one garment volume across both halves");
            helper.assertTrue(lower.setValue(ClothingRackBlock.LEFT_CONNECTED, true).getShape(level, rack)
                    .toAabbs().contains(new AABB(.25, .5, .0625, 1, 1.625, .9375)), "Cover connected hangers");
            helper.assertTrue(lower.setValue(ClothingRackBlock.MOUNT, RackMountType.WALL).setValue(ClothingRackBlock.FACING, Direction.EAST)
                    .getShape(level, rack).toAabbs().contains(new AABB(0, .5, .0625, 1, 1.625, .9375)), "Rotate wall display area");
            helper.assertTrue(lower.getCollisionShape(level, rack) == collision, "Sale must not change rack collision");
            display.price(0, coin, 2);
            var initial = ShopList.quote(display.offers(rack).get(0));
            int revision = display.revision();
            var saved = new net.minecraft.nbt.CompoundTag();
            display.write(saved);
            display.read(saved);
            helper.assertTrue(display.revision() == revision, "Unchanged display retains cached entries");
            checkQuantityLimit(helper, display.offers(rack).get(0));
            var origin = player.position();
            player.setPos(rack.getX() - player.getBlockReach() - .1, rack.getY(), rack.getZ() + .5);
            new ShopInteraction.Action(initial, ShopInteraction.Action.SET_AMOUNT, 13).handle(player);
            helper.assertTrue(display.offers(rack).get(0).amount() == 2, "Reject price edit outside block reach");
            player.setPos(rack.getX() - player.getBlockReach() + .1, rack.getY(), rack.getZ() + .5);
            new ShopInteraction.Action(initial, ShopInteraction.Action.SET_AMOUNT, 3).handle(player);
            new ShopInteraction.Action(initial, ShopInteraction.Action.SET_AMOUNT, 15).handle(player);
            helper.assertTrue(display.offers(rack).get(0).amount() == 3, "Accept in-range edit once and reject stale quote");
            helper.assertTrue(display.revision() != revision, "Price change invalidates cached entries");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            new ShopInteraction.Action(ShopList.quote(display.offers(rack).get(0)), ShopInteraction.Action.SET_FROM_HAND, 0).handle(player);
            helper.assertTrue(display.offers(rack).get(0).payment().isEmpty()
                    && display.offers(rack).get(0).availability(level) == ShopCheck.NO_PRICE, "Unset price cannot be purchased");
            player.setItemInHand(InteractionHand.MAIN_HAND, coin.copy());
            new ShopInteraction.Action(ShopList.quote(display.offers(rack).get(0)), ShopInteraction.Action.SET_FROM_HAND, 0).handle(player);
            helper.assertTrue(display.offers(rack).get(0).amount() == 3 && player.getMainHandItem().getCount() == 1,
                    "Changing payment preserves amount and held item");
            player.setPos(origin);
            var drop = new ItemStack(ModItems.CLOTHING_RACK.get());
            display.drop(drop);
            helper.assertTrue(SalesDisplay.registered(drop) && !drop.getTagElement(SalesDisplay.KEY)
                    .getList("Lines", 10).getCompound(0).contains("Price"), "Retain registration only");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ShopList.change(player, display.offers(rack).get(0), 1);
            cloth.useShop(player);
            var receipt = ShoppingListItem.getList(player.getMainHandItem());
            helper.assertTrue(receipt != null && receipt.getPurchases(table) == 1 && ShopList.lines(receipt).size() == 1,
                    "One receipt has both displays");
            ShopList.lines(receipt).getCompound(0).putInt("Quantity", 2);
            helper.assertTrue(ShopCheck.validate(level, receipt) == ShopCheck.OUT_OF_STOCK, "Insufficient combined stock");
            ShopList.lines(receipt).getCompound(0).putInt("Quantity", 1);
            cloth.priceTag.count = 3;
            helper.assertTrue(ShopCheck.validate(level, receipt) == ShopCheck.STALE, "Reject changed table price");
            cloth.priceTag.count = 2;
            helper.assertTrue(ShopCheck.validate(level, receipt) == ShopCheck.OK, "Restored prices match");
            player.getInventory().setItem(2, coin.copyWithCount(5));
            StockTickerInteractionHandler.interactWithLogisticsManagerAt(player, level, station);
            helper.assertTrue(player.getMainHandItem().isEmpty() && ticker.getReceivedPaymentsHandler().getStackInSlot(0).getCount() == 5,
                    "Create took one list and one payment");
            helper.assertTrue(chest.getItem(0).isEmpty() && chest.getItem(1).getCount() == 1, "Both sources fulfilled");
            keeper.discard();
            helper.succeed();
        });
    }

    private static void checkQuantityLimit(GameTestHelper helper, Offer offer) {
        var lines = new net.minecraft.nbt.ListTag();
        var line = ShopList.quote(offer);
        line.putInt("Quantity", 998);
        lines.add(line);
        helper.assertTrue(ShopList.updateQuantity(lines, offer, 1) == ShopCheck.OK
                && lines.getCompound(0).getInt("Quantity") == 999, "Accept 999 items");
        helper.assertTrue(ShopList.updateQuantity(lines, offer, 1) == ShopCheck.LIMIT
                && lines.getCompound(0).getInt("Quantity") == 999, "Reject 1000 without losing the line");
        helper.assertTrue(ShopList.updateQuantity(lines, offer, -1) == ShopCheck.OK
                && lines.getCompound(0).getInt("Quantity") == 998, "Remove one at the limit");
        lines.getCompound(0).putInt("Quantity", 1);
        helper.assertTrue(ShopList.updateQuantity(lines, offer, -1) == ShopCheck.OK && lines.isEmpty(), "Remove the last item");
        helper.assertTrue(ShopList.updateQuantity(lines, offer, -1) == ShopCheck.UNCHANGED && lines.isEmpty(), "Ignore an absent item");
    }
}
