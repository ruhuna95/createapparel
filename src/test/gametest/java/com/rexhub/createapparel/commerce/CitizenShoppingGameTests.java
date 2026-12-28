package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.citizen.route.CitizenActivityScheduler;
import com.rexhub.createapparel.citizen.route.CitizenPathfindingScheduler;
import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.init.ModEntities;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.stockTicker.PackageOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@GameTestHolder(CreateApparel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CitizenShoppingGameTests {
    private static Citizen buyer(ServerLevel level, BlockPos feet) {
        var buyer = ModEntities.CITIZEN.get().create(level);
        buyer.moveTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
        CitizenActivityScheduler.get(level).forceActive(buyer, CitizenActivityScheduler.Reason.INTERACTION, 100);
        return buyer;
    }

    private static Offer offer(ServerLevel level, BlockPos center) {
        return offer(level, center, new ItemStack(Items.POTION));
    }

    private static Offer offer(ServerLevel level, BlockPos center, ItemStack product) {
        var origin = new PurchasedRegisterRef(UUID.randomUUID(), UUID.randomUUID(), 0, level.dimension().location(), center);
        return new Offer(origin, UUID.randomUUID(), center, "Shop", List.of(new BigItemStack(product, 1)),
                new ItemStack(Currency.current().baseItem()), 1);
    }

    private static CompoundTag saving(Offer offer) {
        var tag = new CompoundTag();
        tag.put("Origin", offer.source().save());
        tag.put("Goods", OrderData.save(com.rexhub.createapparel.TestRegistries.lookup(), offer.goods()));
        tag.putString("Step", "SAVING");
        tag.putInt("MissingDay", -1);
        tag.putLong("Goal", 99);
        return tag;
    }

    private static CompoundTag paid(Citizen buyer, Offer offer, UUID transaction) {
        var delivery = new Delivery();
        delivery.begin(buyer, offer, transaction, 123, Currency.current(), 1);
        delivery.confirm();
        return paid(offer, delivery);
    }

    private static CompoundTag paid(Offer offer, Delivery delivery) {
        var tag = saving(offer);
        tag.putString("Step", "DELIVERY");
        tag.put("Delivery", delivery.save(com.rexhub.createapparel.TestRegistries.lookup()));
        return tag;
    }

    static void checkLastIncomeDay(GameTestHelper helper, BlockPos table) {
        var level = helper.getLevel();
        var buyer = buyer(level, table.west());
        var tag = saving(Offer.at(level, table).get(0));
        tag.putInt("Elapsed", ModConfigs.SERVER.economy.savingDays.get() - 1);
        buyer.shopping().load(tag);
        buyer.wallet().set(2);
        buyer.shopping().income();
        buyer.shopping().tick();
        var result = buyer.shopping().save();
        helper.assertTrue(result.getString("Step").equals("DISPLAY") && result.getLong("Goal") == 2
                && buyer.intents().active() != null, "Use the latest quote on the last income day: " + buyer.shopping().status());
        buyer.shopping().pause();
        CitizenActivityScheduler.get(level).remove(buyer.getUUID());
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void savingExpiresByIncomeWithoutLoadingTheShop(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(5, 3, 5));
        var far = pos.east(16384);
        var buyer = buyer(level, pos);
        var shopping = buyer.shopping();
        shopping.load(saving(offer(level, far)));
        buyer.wallet().advance(0, 10, 100);
        for (int day = 1; day <= 6; day++) {
            if (buyer.wallet().advance(day, 10, 100)) shopping.income();
            shopping.tick();
            var tag = shopping.save();
            helper.assertTrue(tag.getInt("Elapsed") == day && tag.getInt("Missing") == 0
                    && tag.getString("Step").equals("SAVING"), "Unloaded is not out of stock");
        }
        buyer.wallet().load(buyer.wallet().save());
        shopping.load(shopping.save());
        helper.assertTrue(!buyer.wallet().advance(100, 10, 100), "Do not count unloaded income days");
        shopping.tick();
        helper.assertTrue(shopping.save().getInt("Elapsed") == 6, "Six income days survive reload");
        if (buyer.wallet().advance(101, 10, 100)) shopping.income();
        shopping.tick();
        helper.assertTrue(shopping.idle() && shopping.status().contains("saving expired")
                && buyer.wallet().balance() == 80 && !Offer.loaded(level, far), "Release savings without losing money");
        buyer.citizenState().fashion().cooldown(level.getGameTime());
        helper.assertTrue(shopping.canStart(), "Allow other purchases after cooldown");
        CitizenActivityScheduler.get(level).remove(buyer.getUUID());
        helper.succeed();
    }

    private static void assertWait(GameTestHelper helper, CitizenShopping shopping, int loaded, int unloaded) {
        var receipt = shopping.save().getCompound("Delivery");
        helper.assertTrue(receipt.getInt("Wait") == loaded && receipt.getInt("UnloadedWait") == unloaded,
                "Unexpected delivery clocks: " + shopping.status());
    }

    private static Citizen transfer(Citizen buyer, ServerLevel destination) {
        CitizenActivityScheduler.get((ServerLevel) buyer.level()).remove(buyer.getUUID());
        var moved = ModEntities.CITIZEN.get().create(destination);
        moved.restoreFrom(buyer);
        CitizenActivityScheduler.get(destination).forceActive(moved, CitizenActivityScheduler.Reason.INTERACTION, 100);
        return moved;
    }

    static void checkDimensionTimeout(GameTestHelper helper, Citizen buyer, Offer offer, Delivery delivery) {
        var level = helper.getLevel();
        var nether = Objects.requireNonNull(level.getServer().getLevel(Level.NETHER));
        buyer.shopping().load(paid(offer, delivery));
        var away = transfer(buyer, nether);
        for (int i = 0; i < 2000; i++) away.shopping().tick();
        assertWait(helper, away.shopping(), 1200, 4000);
        away.shopping().load(away.shopping().save());
        var back = transfer(away, level);
        back.shopping().tick();
        assertWait(helper, back.shopping(), 1199, 4000);
        away = transfer(back, nether);
        for (int i = 0; i < 3999; i++) away.shopping().tick();
        assertWait(helper, away.shopping(), 1199, 1);
        away.shopping().tick();
        helper.assertTrue(away.shopping().idle() && !away.shopping().save().contains("Delivery")
                        && away.shopping().status().contains("store unloaded timeout") && away.wallet().balance() == 0
                        && away.intents().active() == null && away.shoppingVisual().item().isEmpty(),
                "Release buyer after 6000 cumulative ticks away without refund: " + away.shopping().status());
        back = transfer(away, level);
        back.shopping().tick();
        helper.assertTrue(back.shopping().idle() && back.wallet().balance() == 0, "Do not resume an expired order");
        CitizenActivityScheduler.get(level).remove(back.getUUID());
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void anotherDimensionSharesUnloadedTimeAndIgnoresLocalParcels(GameTestHelper helper) {
        var level = helper.getLevel();
        var nether = Objects.requireNonNull(level.getServer().getLevel(Level.NETHER));
        var pos = helper.absolutePos(new BlockPos(5, 3, 5));
        var id = UUID.randomUUID();
        var machine = CommerceGameTests.packageAt(helper, pos, id, 0);
        var buyer = buyer(nether, pos.west());
        var far = pos.east(16384);
        buyer.shopping().load(paid(buyer, offer(nether, far), id));
        buyer.shopping().tick();
        assertWait(helper, buyer.shopping(), 1200, 5999);
        var away = transfer(buyer, level);
        var tag = away.shopping().save();
        tag.getCompound("Delivery").putLong("Ticker", pos.asLong());
        away.shopping().load(tag);
        for (int i = 0; i < 60; i++) away.shopping().tick();
        assertWait(helper, away.shopping(), 1200, 5939);
        helper.assertTrue(!machine.heldBox.isEmpty() && away.intents().active() == null && !Offer.loaded(nether, far),
                "Ignore matching parcels in the wrong dimension without loading the shop");
        CitizenActivityScheduler.get(level).remove(away.getUUID());
        helper.succeed();
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void resumePackagePickupAndDrinkAcrossDimensions(GameTestHelper helper) {
        var potion = new ItemStack(Items.POTION);
        checkTravelAfterPickup(helper, potion, PackageItem.containing(List.of(potion)), ShoppingVisual.Motion.DRINK);
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void resumeBagPickupAndEatAcrossDimensions(GameTestHelper helper) {
        var apple = new ItemStack(Items.APPLE);
        var bag = new ItemStack(ShoppingBags.ITEMS.get(0).get());
        bag.applyComponents(PackageItem.containing(List.of(apple)).getComponentsPatch());
        checkTravelAfterPickup(helper, apple, bag, ShoppingVisual.Motion.EAT);
    }

    private static void checkTravelAfterPickup(GameTestHelper helper, ItemStack product, ItemStack box, ShoppingVisual.Motion motion) {
        var level = helper.getLevel();
        var nether = Objects.requireNonNull(level.getServer().getLevel(Level.NETHER));
        var pos = helper.absolutePos(new BlockPos(5, 3, 5));
        var id = UUID.randomUUID();
        var packageItem = box.getItem();
        var machine = CommerceGameTests.packageAt(helper, pos, id, 0, box);
        var buyer = buyer(level, pos.west());
        buyer.shopping().load(paid(buyer, offer(level, pos, product), id));
        var away = transfer(buyer, nether);
        away.shopping().tick();
        var back = transfer(away, level);
        for (int i = 0; i < 60 && !machine.heldBox.isEmpty(); i++) back.shopping().tick();
        helper.assertTrue(machine.heldBox.isEmpty() && !back.shoppingVisual().item().isEmpty(), "Resume pickup on return");
        int wait = back.shopping().save().getCompound("Delivery").getInt("Wait");
        away = transfer(back, nether);
        for (int i = 0; i < 14; i++) away.shopping().tick();
        helper.assertTrue(away.shoppingVisual().motion() == ShoppingVisual.Motion.CARRY
                && away.shoppingVisual().item().is(packageItem), "Restore the held package");
        away.shopping().tick();
        helper.assertTrue(away.shoppingVisual().motion() == motion
                && away.shoppingVisual().item().is(product.getItem()), "Open the parcel away from the shop");
        back = transfer(away, level);
        back.shopping().tick();
        away = transfer(back, nether);
        for (int i = 0; i < 38; i++) away.shopping().tick();
        assertWait(helper, away.shopping(), wait, 5999);
        helper.assertTrue(away.shoppingVisual().motion() == motion, "Resume the meal after transfer");
        away.shopping().tick();
        helper.assertTrue(away.shopping().idle() && away.shopping().save().getString("Failure").isEmpty()
                && away.shoppingVisual().item().isEmpty(), "Finish one meal after 40 ticks");
        CitizenActivityScheduler.get(nether).remove(away.getUUID());
        helper.succeed();
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void deliveryUsesSeparatePersistentClocksAndReleasesTheBuyer(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(5, 3, 5));
        var far = pos.east(16384);
        var buyer = buyer(level, pos);
        var shopping = buyer.shopping();
        var activity = CitizenActivityScheduler.get(level);
        var tag = paid(buyer, offer(level, far), UUID.randomUUID());
        tag.getCompound("Delivery").remove("UnloadedWait");
        shopping.load(tag);
        buyer.wallet().set(14);
        assertWait(helper, shopping, 1200, 6000);
        activity.remove(buyer.getUUID());
        shopping.tick();
        activity.forceActive(buyer, CitizenActivityScheduler.Reason.INTERACTION, 100);
        var boat = new Boat(level, pos.getX(), pos.getY(), pos.getZ());
        helper.assertTrue(buyer.startRiding(boat, true), "Mount for pause check");
        shopping.tick();
        buyer.stopRiding();
        assertWait(helper, shopping, 1200, 6000);
        for (int i = 0; i < 2000; i++) shopping.tick();
        assertWait(helper, shopping, 1200, 4000);
        tag = shopping.save();
        tag.getCompound("Delivery").putLong("Ticker", pos.asLong());
        shopping.load(tag);
        for (int i = 0; i < 11; i++) shopping.tick();
        assertWait(helper, shopping, 1189, 4000);
        tag = shopping.save();
        tag.getCompound("Delivery").putLong("Ticker", far.asLong());
        shopping.load(tag);
        for (int i = 0; i < 3999; i++) shopping.tick();
        assertWait(helper, shopping, 1189, 1);
        helper.assertTrue(shopping.status().contains("wait=1189 unloadedWait=1"), "Expose both counters");
        helper.assertTrue(shopping.moveTo(Vec3.atBottomCenterOf(pos.east())), "Start a pickup route");
        var paths = CitizenPathfindingScheduler.get(level);
        paths.submit(buyer, CitizenPathfindingScheduler.Priority.SAFETY, () -> true, () -> {});
        shopping.tick();
        helper.assertTrue(shopping.idle() && !shopping.busy() && !shopping.save().contains("Delivery")
                && shopping.status().contains("store unloaded timeout") && buyer.intents().active() == null
                && !buyer.routeMovement().hasDestination() && !paths.pending(buyer) && buyer.shoppingVisual().item().isEmpty()
                && buyer.wallet().balance() == 14 && !Offer.loaded(level, far)
                && buyer.citizenState().fashion().cooldownUntil() == level.getGameTime() + ModConfigs.COMMON.fashion.failureCooldown.get(),
                "Timeout releases the buyer without refund or chunk load: " + shopping.status());
        activity.remove(buyer.getUUID());
        helper.succeed();
    }

    @GameTest(template = "release_retail", batch = "commerce_pickup", timeoutTicks = 400)
    public static void navigateAroundAnEnclosedPickupPoint(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(7, 3, 6));
        for (int x = -5; x <= 3; x++) for (int z = -4; z <= 4; z++)
            level.setBlockAndUpdate(pos.offset(x, -1, z), Blocks.STONE.defaultBlockState());
        var nearest = pos.west();
        for (var wall : List.of(nearest.north(), nearest.south(), nearest.west()))
            for (int y = 0; y <= 2; y++) level.setBlockAndUpdate(wall.above(y), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(nearest.above(2), Blocks.STONE.defaultBlockState());
        var id = UUID.randomUUID();
        var machine = CommerceGameTests.packageAt(helper, pos, id, 0);
        var buyer = buyer(level, pos.west(4));
        level.addFreshEntity(buyer);
        CitizenActivityScheduler.get(level).forceActive(buyer, CitizenActivityScheduler.Reason.INTERACTION, 400);
        buyer.shopping().load(paid(buyer, offer(level, pos), id));
        var targets = new java.util.LinkedHashSet<BlockPos>();
        helper.onEachTick(() -> {
            var intent = buyer.intents().active();
            if (intent != null && intent.position() != null) targets.add(BlockPos.containing(intent.position()));
            if (!machine.heldBox.isEmpty()) {
                helper.assertTrue(helper.getTick() < 390, "Pickup stalled at " + buyer.position() + " via " + targets);
                return;
            }
            helper.assertTrue(targets.size() >= 2 && targets.iterator().next().equals(nearest)
                    && buyer.routeMovement().navigationRequests() >= 2 && buyer.shoppingVisual().item().getItem() instanceof
                    com.simibubi.create.content.logistics.box.PackageItem, "Walk around the wall via another side: " + targets);
            buyer.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "release_retail", batch = "commerce")
    public static void retryDifferentSidesBeforeExcludingThePackage(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(7, 3, 6));
        var buyer = buyer(level, pos.west(4));
        var id = UUID.randomUUID();
        var machine = CommerceGameTests.packageAt(helper, pos, id, 0);
        for (var side : Direction.Plane.HORIZONTAL)
            level.setBlockAndUpdate(pos.relative(side).below(), Blocks.STONE.defaultBlockState());
        var shopping = buyer.shopping();
        shopping.load(paid(buyer, offer(level, pos), id));
        for (int i = 0; i < 45 && buyer.intents().active() == null; i++) shopping.tick();
        var first = buyer.intents().active();
        helper.assertTrue(first != null && BlockPos.containing(first.position()).equals(pos.west()), "Nearest side first");
        var paths = CitizenPathfindingScheduler.get(level);
        paths.submit(buyer, CitizenPathfindingScheduler.Priority.SAFETY, () -> true, () -> {});
        for (int i = 0; i < 110; i++) shopping.tick();
        helper.assertTrue(buyer.intents().active() == first, "Queued path is not a failed approach");
        paths.cancel(buyer);
        var attempted = new HashSet<Vec3>();
        for (int i = 0; i < 4; i++) {
            var active = buyer.intents().active();
            helper.assertTrue(active != null && attempted.add(active.position()), "Try each side once before cooling down");
            for (int tick = 0; tick < 100; tick++) shopping.tick();
        }
        helper.assertTrue(buyer.intents().active() == null && !machine.heldBox.isEmpty(), "Exhausted all approaches");
        for (int i = 0; i < 100; i++) shopping.tick();
        helper.assertTrue(buyer.intents().active() == null, "Do not immediately restart the same route");
        for (int i = 0; i < 45 && buyer.intents().active() == null; i++) shopping.tick();
        helper.assertTrue(buyer.intents().active() != null, "Retry the parcel after cooldown");
        buyer.intents().cancel();
        shopping.tick();
        var alternate = buyer.intents().active();
        helper.assertTrue(alternate != null && !alternate.position().equals(first.position()), "Change sides on path cancellation");
        var target = alternate.position();
        buyer.moveTo(target.x, target.y, target.z);
        shopping.tick();
        helper.assertTrue(machine.heldBox.isEmpty() && buyer.intents().active() == null, "Receive from the alternate side");
        var tag = shopping.save();
        tag.getCompound("Delivery").putInt("UnloadedWait", 1);
        tag.getCompound("Delivery").putLong("Ticker", pos.east(16384).asLong());
        shopping.load(tag);
        int wait = tag.getCompound("Delivery").getInt("Wait");
        for (int i = 0; i < 54; i++) shopping.tick();
        assertWait(helper, shopping, wait, 1);
        shopping.tick();
        helper.assertTrue(shopping.idle() && shopping.status().endsWith("failure="), "Finish opening and drinking without timing out");
        CitizenActivityScheduler.get(level).remove(buyer.getUUID());
        helper.succeed();
    }
}
