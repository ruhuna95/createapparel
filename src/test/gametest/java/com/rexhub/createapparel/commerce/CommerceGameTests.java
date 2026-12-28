package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.garment.GarmentDefinitionManager;
import com.rexhub.createapparel.garment.GarmentItem;
import com.rexhub.createapparel.recipe.SewingRecipe;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.box.PackageItem;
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
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(CreateApparel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CommerceGameTests {
    @GameTest(template = "release_retail", batch = "commerce", timeoutTicks = 220)
    public static void citizenPaymentDispatchAndPickupUseOneRealOrder(GameTestHelper helper) {
        runCitizenOrder(helper, false);
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void dimensionTimeoutKeepsPaymentSaleAndUnclaimedBag(GameTestHelper helper) {
        runCitizenOrder(helper, true);
    }

    private static void runCitizenOrder(GameTestHelper helper, boolean leaveDimension) {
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
        var manager = com.rexhub.createapparel.citizen.population.CitizenPopulationManager.get(level);
        var panel = station.east(2);
        level.setBlockAndUpdate(panel.south(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(panel, ModBlocks.CITIZEN_GAUGE.get().defaultBlockState());
        var gauge = (com.rexhub.createapparel.block.entity.CitizenGaugeBlockEntity) level.getBlockEntity(panel);
        gauge.initialize(station);
        var district = manager.register(gauge);
        manager.settings(district.id(), 2, 0);
        var economy = manager.economy(district);
        var restored = new Delivery();
        int[] ticks = new int[2];
        helper.onEachTick(() -> {
            if (helper.getTick() < 15) return;
            if (helper.getTick() > 15) {
                boolean done = restored.tick(buyer, buyer.shopping());
                var visual = buyer.shoppingVisual();
                helper.assertTrue(buyer.getMainHandItem().is(Items.STICK) && !buyer.isUsingItem(), "Display never replaces equipment");
                if (visual.item().getItem() instanceof ShoppingBags.Bag) {
                    helper.assertTrue(visual.item().getComponentsPatch().isEmpty(), "Only bag appearance is sent");
                    if (++ticks[0] == 7) {
                        var save = restored.save(com.rexhub.createapparel.TestRegistries.lookup());
                        helper.assertTrue(ItemStack.parseOptional(helper.getLevel().registryAccess(), save.getCompound("PendingBox")).is(visual.item().getItem()), "Exact bag saved");
                        buyer.showShoppingVisual(ShoppingVisual.NONE);
                        restored.load(buyer, save);
                    }
                } else if (visual.motion() == ShoppingVisual.Motion.EAT) {
                    helper.assertTrue(visual.item().is(Items.SPIDER_EYE), "Show purchased food");
                    if (++ticks[1] == 20) {
                        buyer.showShoppingVisual(ShoppingVisual.NONE);
                        restored.load(buyer, restored.save(com.rexhub.createapparel.TestRegistries.lookup()));
                    }
                }
                if (!done) return;
                helper.assertTrue(ticks[0] == 15 && ticks[1] == 40 && visual.item().isEmpty(), "One opening and one meal across saves");
                helper.assertTrue(economy.total() == 3 && buyer.wallet().balance() == 0, "No second sale at pickup");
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
            helper.assertTrue(economy.total() == 0, "No sale before payment");
            payments.extractItem(0, 64, false);
            helper.assertTrue(ticker.getAccurateSummary().getCountOf(goods.stack) == 5, "Stock Link sees chest");
            helper.assertTrue(CitizenCheckout.order(buyer, offer, delivery), "Accept exact balance");
            helper.assertTrue(buyer.wallet().balance() == 0 && payments.getStackInSlot(0).getCount() == 3, "Paid once");
            helper.assertTrue(chest.getItem(0).getCount() == 3 && machine.heldBox.getItem() instanceof ShoppingBags.Bag, "Packed two");
            helper.assertTrue(delivery.save(com.rexhub.createapparel.TestRegistries.lookup()).getBoolean("Confirmed"), "Dispatch confirmed");
            helper.assertTrue(economy.total() == 3, "Sale already recorded before pickup");
            if (leaveDimension) {
                var bag = machine.heldBox.copy();
                CitizenShoppingGameTests.checkDimensionTimeout(helper, buyer, offer, delivery);
                helper.assertTrue(economy.total() == 3 && payments.getStackInSlot(0).getCount() == 3
                        && chest.getItem(0).getCount() == 3 && ItemStack.matches(bag, machine.heldBox),
                        "Timeout preserves the sale, payment and original parcel");
                helper.succeed();
                return;
            }
            var unconfirmed = delivery.save(com.rexhub.createapparel.TestRegistries.lookup());
            unconfirmed.remove("Confirmed");
            restored.load(buyer, unconfirmed);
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
        var player = new ServerPlayer(level.getServer(), level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Shopper"), net.minecraft.server.level.ClientInformation.createDefault()) {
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
            buyer.citizenState().fashion().setForceFashion(true);
            var motions = java.util.EnumSet.noneOf(ShoppingVisual.Motion.class);
            boolean[] seen = new boolean[2];
            var scheduler = com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.get(level);
            scheduler.forceActive(buyer, com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.Reason.INTERACTION, 500);
            helper.onEachTick(() -> {
                if (helper.getTick() <= 16) return;
                var visual = buyer.shoppingVisual();
                if (!visual.item().isEmpty()) {
                    motions.add(visual.motion());
                    if (AllItems.SHOPPING_LIST.isIn(visual.item())) {
                        helper.assertTrue(!buyer.shopping().paid() && visual.item().getComponentsPatch().isEmpty(), "List is cosmetic and unpaid");
                        seen[0] = true;
                    }
                    if (PackageItem.isPackage(visual.item())) seen[1] = true;
                }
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
                helper.assertTrue(seen[0] && seen[1] && motions.contains(ShoppingVisual.Motion.HANDOFF)
                        && motions.contains(ShoppingVisual.Motion.EAT) && visual.item().isEmpty(), "List, handoff, package and meal under Force Fashion");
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
            cloth.requestData = new com.simibubi.create.content.logistics.redstoneRequester.AutoRequestData(PackageOrderWithCrafts.simple(List.of(new BigItemStack(new ItemStack(Items.APPLE), 2))),
                "", station.subtract(table), level.dimension().location().toString(), true);
            cloth.priceTag.setFilter(coin.copy());
            cloth.priceTag.count = 2;
            if (autonomous) {
                CitizenShoppingGameTests.checkLastIncomeDay(helper, table);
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
            helper.assertTrue(level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, rack, null) == null,
                    "Sales displays must not expose an automation inventory");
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
            display.price(level.registryAccess(), 0, coin, 2);
            var initial = ShopList.quote(helper.getLevel().registryAccess(), display.offers(level.registryAccess(), rack).get(0));
            int revision = display.revision();
            var saved = new net.minecraft.nbt.CompoundTag();
            display.write(saved);
            display.read(saved);
            helper.assertTrue(display.revision() == revision, "Unchanged display retains cached entries");
            checkQuantityLimit(helper, display.offers(level.registryAccess(), rack).get(0));
            var origin = player.position();
            player.setPos(rack.getX() - player.blockInteractionRange() - .1, rack.getY(), rack.getZ() + .5);
            new ShopInteraction.Action(initial, ShopInteraction.Action.SET_AMOUNT, 13).handle(player);
            helper.assertTrue(display.offers(level.registryAccess(), rack).get(0).amount() == 2, "Reject price edit outside block reach");
            player.setPos(rack.getX() - player.blockInteractionRange() + .1, rack.getY(), rack.getZ() + .5);
            new ShopInteraction.Action(initial, ShopInteraction.Action.SET_AMOUNT, 3).handle(player);
            new ShopInteraction.Action(initial, ShopInteraction.Action.SET_AMOUNT, 15).handle(player);
            helper.assertTrue(display.offers(level.registryAccess(), rack).get(0).amount() == 3, "Accept in-range edit once and reject stale quote");
            helper.assertTrue(display.revision() != revision, "Price change invalidates cached entries");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            new ShopInteraction.Action(ShopList.quote(helper.getLevel().registryAccess(), display.offers(level.registryAccess(), rack).get(0)), ShopInteraction.Action.SET_FROM_HAND, 0).handle(player);
            helper.assertTrue(display.offers(level.registryAccess(), rack).get(0).payment().isEmpty()
                    && display.offers(level.registryAccess(), rack).get(0).availability(level) == ShopCheck.NO_PRICE, "Unset price cannot be purchased");
            player.setItemInHand(InteractionHand.MAIN_HAND, coin.copy());
            new ShopInteraction.Action(ShopList.quote(helper.getLevel().registryAccess(), display.offers(level.registryAccess(), rack).get(0)), ShopInteraction.Action.SET_FROM_HAND, 0).handle(player);
            helper.assertTrue(display.offers(level.registryAccess(), rack).get(0).amount() == 3 && player.getMainHandItem().getCount() == 1,
                    "Changing payment preserves amount and held item");
            player.setPos(origin);
            var drop = new ItemStack(ModItems.CLOTHING_RACK.get());
            display.drop(drop);
            helper.assertTrue(SalesDisplay.registered(drop) && !com.rexhub.createapparel.item.ItemData.readOrEmpty(drop).getCompound(SalesDisplay.KEY)
                    .getList("Lines", 10).getCompound(0).contains("Price"), "Retain registration only");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ShopList.change(player, display.offers(level.registryAccess(), rack).get(0), 1);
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
        var line = ShopList.quote(helper.getLevel().registryAccess(), offer);
        line.putInt("Quantity", 998);
        lines.add(line);
        helper.assertTrue(ShopList.updateQuantity(helper.getLevel().registryAccess(), lines, offer, 1) == ShopCheck.OK
                && lines.getCompound(0).getInt("Quantity") == 999, "Accept 999 items");
        helper.assertTrue(ShopList.updateQuantity(helper.getLevel().registryAccess(), lines, offer, 1) == ShopCheck.LIMIT
                && lines.getCompound(0).getInt("Quantity") == 999, "Reject 1000 without losing the line");
        helper.assertTrue(ShopList.updateQuantity(helper.getLevel().registryAccess(), lines, offer, -1) == ShopCheck.OK
                && lines.getCompound(0).getInt("Quantity") == 998, "Remove one at the limit");
        lines.getCompound(0).putInt("Quantity", 1);
        helper.assertTrue(ShopList.updateQuantity(helper.getLevel().registryAccess(), lines, offer, -1) == ShopCheck.OK && lines.isEmpty(), "Remove the last item");
        helper.assertTrue(ShopList.updateQuantity(helper.getLevel().registryAccess(), lines, offer, -1) == ShopCheck.UNCHANGED && lines.isEmpty(), "Ignore an absent item");
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void everyGarmentRecipeHasAPrice(GameTestHelper helper) {
        var level = helper.getLevel();
        var missing = new java.util.HashSet<>(GarmentDefinitionManager.all().stream().map(d -> d.id()).toList());
        int variants = 0;
        for (var recipe : level.getRecipeManager().getRecipes()) {
            if (!recipe.id().getNamespace().equals(CreateApparel.MOD_ID)) continue;
            var output = recipe.value().getResultItem(level.registryAccess());
            if (!(output.getItem() instanceof GarmentItem)) continue;
            missing.remove(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(output.getItem()));
            if (recipe.value() instanceof SewingRecipe stitch) {
                for (var tag : stitch.fabricTags()) {
                    var stack = output.copy();
                    var material = new net.minecraft.nbt.CompoundTag();
                    material.putString("material", GarmentPrices.material(tag.location().toString()));
                    com.rexhub.createapparel.item.ItemData.update(stack, data -> data.put("GarmentData", material));
                    helper.assertTrue(GarmentPrices.recommend(level, stack).orElse(0) > 0, recipe.id() + " " + tag);
                    variants++;
                }
            } else {
                helper.assertTrue(GarmentPrices.recommend(level, output).orElse(0) > 0, recipe.id() + " " + output.getComponentsPatch());
                variants++;
            }
        }
        helper.assertTrue(missing.isEmpty() && variants >= 586, "Missing garments " + missing + ", variants " + variants);
        helper.succeed();
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void blockedFragmentDoesNotStarveAnotherAndCanMove(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(new BlockPos(5, 2, 5));
        var buyer = ModEntities.CITIZEN.get().create(level);
        buyer.moveTo(center.getX() + .5, center.getY(), center.getZ() + .5);
        var scheduler = com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.get(level);
        scheduler.forceActive(buyer, com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.Reason.INTERACTION, 100);
        var origin = new PurchasedRegisterRef(UUID.randomUUID(), UUID.randomUUID(), 0, level.dimension().location(), center);
        var offer = new Offer(origin, UUID.randomUUID(), center, "Shop",
                List.of(new BigItemStack(new ItemStack(Items.POTION), 2)), new ItemStack(Currency.current().baseItem()), 1);
        var delivery = new Delivery();
        var id = UUID.randomUUID();
        delivery.begin(buyer, offer, id, 123, Currency.current(), 1);
        var blocked = packageAt(helper, center.east(2), id, 0);
        var open = packageAt(helper, center.west(3), id, 1);
        for (var side : Direction.Plane.HORIZONTAL) {
            var wall = blocked.getBlockPos().relative(side);
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
        }
        helper.assertTrue(delivery.mine(open.heldBox) && delivery.mine(blocked.heldBox), "Both fragments match before routing");
        level.setBlockAndUpdate(center.west(2).below(), Blocks.STONE.defaultBlockState());
        for (int i = 0; i < 85 && buyer.intents().active() == null; i++) delivery.tick(buyer, buyer.shopping());
        helper.assertTrue(buyer.intents().active() != null && buyer.intents().active().position().x < center.getX(),
                "Skip the nearer, inaccessible package: " + buyer.intents().active() + " " + delivery.status());
        buyer.moveTo(center.getX() - 1.5, center.getY(), center.getZ() + .5);
        delivery.tick(buyer, buyer.shopping());
        helper.assertTrue(open.heldBox.isEmpty() && !blocked.heldBox.isEmpty(), "Take only the accessible fragment");
        open.heldBox = blocked.heldBox;
        blocked.heldBox = ItemStack.EMPTY;
        scheduler.remove(buyer.getUUID());
        int drinks = 0;
        for (int i = 0; i < 110; i++) {
            if (delivery.tick(buyer, buyer.shopping())) break;
            if (buyer.shoppingVisual().motion() == ShoppingVisual.Motion.DRINK) drinks++;
        }
        helper.assertTrue(delivery.success() && drinks == 40 && open.heldBox.isEmpty()
                && buyer.getMainHandItem().isEmpty() && buyer.shoppingVisual().item().isEmpty(), "Two fragments, one cosmetic drink");
        helper.succeed();
    }

    static com.simibubi.create.content.logistics.packager.PackagerBlockEntity packageAt(
            GameTestHelper helper, BlockPos pos, UUID transaction, int index) {
        return packageAt(helper, pos, transaction, index, PackageItem.containing(List.of(new ItemStack(Items.POTION))));
    }

    static com.simibubi.create.content.logistics.packager.PackagerBlockEntity packageAt(
            GameTestHelper helper, BlockPos pos, UUID transaction, int index, ItemStack box) {
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos, AllBlocks.PACKAGER.getDefaultState());
        var machine = (com.simibubi.create.content.logistics.packager.PackagerBlockEntity) level.getBlockEntity(pos);
        PackageItem.setOrder(box, 123, 0, true, index, index == 1, null);
        com.rexhub.createapparel.item.ItemData.update(box, data -> data.putUUID(CitizenCheckout.TRANSACTION, transaction));
        machine.animationInward = false;
        machine.heldBox = box;
        com.rexhub.createapparel.fashion.FashionWorldIndex.get(level).update(machine, true);
        return machine;
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void forceFashionOnlyCancelsUnpaidClothing(GameTestHelper helper) {
        var level = helper.getLevel();
        var buyer = ModEntities.CITIZEN.get().create(level);
        var origin = new PurchasedRegisterRef(UUID.randomUUID(), UUID.randomUUID(), 0, level.dimension().location(), BlockPos.ZERO);
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.put("Origin", origin.save());
        var goods = new java.util.ArrayList<BigItemStack>();
        goods.add(new BigItemStack(new ItemStack(Items.APPLE), 1));
        for (boolean mixed : new boolean[]{false, true}) {
            if (mixed) goods.add(new BigItemStack(new ItemStack(ModItems.T_SHIRT.get()), 1));
            tag.put("Goods", OrderData.save(com.rexhub.createapparel.TestRegistries.lookup(), goods));
            for (String step : List.of("SAVING", "DISPLAY", "BROWSE", "KEEPER", "HANDOFF", "DELIVERY")) {
                tag.putString("Step", step);
                buyer.citizenState().fashion().setForceFashion(false);
                buyer.shopping().load(tag);
                buyer.citizenState().fashion().setForceFashion(true);
                buyer.shopping().enforceFashionLock();
                boolean cancel = mixed && !step.equals("DELIVERY");
                helper.assertTrue(buyer.shopping().idle() == cancel, "Incorrect lock for " + step + " mixed=" + mixed);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void inaccessibleBoxTimesOutWithoutRefund(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = helper.absolutePos(new BlockPos(5, 2, 5));
        var buyer = ModEntities.CITIZEN.get().create(level);
        buyer.moveTo(center.getX() + .75, center.getY(), center.getZ() + .5);
        var origin = new PurchasedRegisterRef(UUID.randomUUID(), UUID.randomUUID(), 0, level.dimension().location(), center);
        var offer = new Offer(origin, UUID.randomUUID(), center, "Shop",
                List.of(new BigItemStack(new ItemStack(Items.POTION), 1)), new ItemStack(Currency.current().baseItem()), 1);
        var delivery = new Delivery();
        var transaction = UUID.randomUUID();
        delivery.begin(buyer, offer, transaction, 123, Currency.current(), 1);
        var machine = packageAt(helper, center.east(2), transaction, 0);
        level.setBlockAndUpdate(center.east(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(center.east().above(), Blocks.STONE.defaultBlockState());
        helper.assertTrue(buyer.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(machine.getBlockPos())) <= 4,
                "The obstructed package must be within pickup range");
        var balance = buyer.wallet().balance();
        int limit = delivery.save(com.rexhub.createapparel.TestRegistries.lookup()).getInt("Wait");
        for (int i = 0; i < limit; i++)
            helper.assertTrue(!delivery.tick(buyer, buyer.shopping()), "Stay within the delivery deadline");
        helper.assertTrue(delivery.tick(buyer, buyer.shopping()) && !delivery.success() && !machine.heldBox.isEmpty()
                && buyer.wallet().balance() == balance && buyer.shoppingVisual().item().isEmpty(),
                "No collection through a wall, refund or redelivery after timeout");
        helper.succeed();
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void legacyMealRestoresTheHandAndDoesNotDropTheVisual(GameTestHelper helper) {
        var level = helper.getLevel();
        var buyer = ModEntities.CITIZEN.get().create(level);
        var origin = new PurchasedRegisterRef(UUID.randomUUID(), UUID.randomUUID(), 0, level.dimension().location(), BlockPos.ZERO);
        var offer = new Offer(origin, UUID.randomUUID(), BlockPos.ZERO, "Shop",
                List.of(new BigItemStack(new ItemStack(Items.CHORUS_FRUIT), 1)), new ItemStack(Currency.current().baseItem()), 1);
        var delivery = new Delivery();
        delivery.begin(buyer, offer, UUID.randomUUID(), 123, Currency.current(), 1);
        var old = delivery.save(com.rexhub.createapparel.TestRegistries.lookup());
        old.remove("Meal");
        old.putInt("Eating", 18);
        old.put("Previous", new ItemStack(Items.STICK).save(com.rexhub.createapparel.TestRegistries.lookup()));
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.put("Origin", origin.save());
        tag.putString("Step", "DELIVERY");
        tag.put("Delivery", old);
        buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHORUS_FRUIT));
        buyer.shopping().load(tag);
        helper.assertTrue(buyer.getMainHandItem().is(Items.STICK), "Restore legacy equipment on load");
        var scheduler = com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.get(level);
        scheduler.forceActive(buyer, com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.Reason.INTERACTION, 100);
        buyer.shopping().tick();
        helper.assertTrue(buyer.shoppingVisual().item().is(Items.CHORUS_FRUIT), "Continue legacy meal");
        buyer.shopping().pause();
        helper.assertTrue(buyer.shoppingVisual().item().isEmpty() && buyer.shopping().paid(), "Pause cosmetic display only");
        buyer.shopping().load(buyer.shopping().save());
        buyer.shopping().tick();
        buyer.shopping().dying();
        helper.assertTrue(buyer.shoppingVisual().item().isEmpty() && buyer.getMainHandItem().is(Items.STICK)
                && !buyer.isUsingItem(), "Only original equipment survives for normal death handling");
        scheduler.remove(buyer.getUUID());
        helper.succeed();
    }
}
