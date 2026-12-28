package com.rexhub.createapparel.gametest;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.commerce.*;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.box.PackageStyles;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.tableCloth.ShoppingListItem.ShoppingList;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder(CreateApparel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RetailSetupGameTests {
    private RetailSetupGameTests() { }

    @GameTest(template = "apparel_state", batch = "retail_setup")
    public static void legacyOriginCannotResolveAtReusedPosition(GameTestHelper helper) {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putUUID("RegisterId", java.util.UUID.randomUUID());
        tag.putString("Dimension", helper.getLevel().dimension().location().toString());
        tag.putLong("Pos", 0);
        helper.assertTrue(PurchasedRegisterRef.load(tag) == null, "Old registers must not resolve");
        var ref = new PurchasedRegisterRef(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(),
                2, helper.getLevel().dimension().location(), BlockPos.ZERO);
        helper.assertTrue(ref.equals(PurchasedRegisterRef.load(ref.save())), "Persistent display identity and line");
        helper.succeed();
    }

    @GameTest(template = "apparel_state", batch = "retail_setup")
    public static void extraLinesSurviveCreateRoundTripAndCannotPayForMissingEquipment(GameTestHelper helper) {
        var list = new ShoppingList(new java.util.ArrayList<>(), UUID.randomUUID(), UUID.randomUUID());
        var extra = new CompoundTag();
        extra.put("Item", new ItemStack(Items.APPLE).save(helper.getLevel().registryAccess()));
        extra.put("Payment", new ItemStack(Items.EMERALD).save(helper.getLevel().registryAccess()));
        extra.putInt("Amount", 3);
        extra.putInt("Quantity", 2);
        ShopList.lines(list).add(extra);
        var stack = com.simibubi.create.content.logistics.tableCloth.ShoppingListItem.saveList(
                com.simibubi.create.AllItems.SHOPPING_LIST.asStack(), list, "shop");
        var loaded = com.simibubi.create.content.logistics.tableCloth.ShoppingListItem.getList(
                ItemStack.parseOptional(helper.getLevel().registryAccess(), (CompoundTag) stack.save(helper.getLevel().registryAccess())));
        var totals = loaded.bakeEntries(helper.getLevel(), null);
        helper.assertTrue(totals.getFirst().getCountOf(new ItemStack(Items.APPLE)) == 2, "Order count");
        helper.assertTrue(totals.getSecond().getCountOf(new ItemStack(Items.EMERALD)) == 6, "Payment count");
        helper.assertTrue(ShopCheck.validate(helper.getLevel(), loaded) == ShopCheck.STALE, "Reject unresolvable display");
        helper.succeed();
    }

    @GameTest(template = "apparel_state", batch = "retail_setup")
    public static void bagsDoNotPolluteCreateAndKeepAllPackageData(GameTestHelper helper) {
        helper.assertTrue(ShoppingBags.ITEMS.size() == 74, "All bag types");
        for (var entry : ShoppingBags.ITEMS) {
            var bag = (ShoppingBags.Bag) entry.get();
            helper.assertTrue(!PackageStyles.ALL_BOXES.contains(bag) && !PackageStyles.STANDARD_BOXES.contains(bag)
                    && !PackageStyles.RARE_BOXES.contains(bag), "Independent selection pools");
        }
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(new BlockPos(1, 1, 1)), ShoppingBags.BAGGER.get().defaultBlockState());
        var machine = (ShoppingBags.Bagger) helper.getLevel().getBlockEntity(helper.absolutePos(new BlockPos(1, 1, 1)));
        new BagSettings(2, 4, BagSettings.NONE).save(machine.getPersistentData());
        var box = PackageItem.containing(java.util.List.of(new ItemStack(Items.APPLE, 3)));
        PackageItem.addAddress(box, "market");
        PackageItem.setOrder(box, -23, 1, true, 2, true, PackageOrderWithCrafts.empty());
        var bag = ShoppingBags.convert(machine, box);
        helper.assertTrue(bag.is(ShoppingBags.ITEMS.get(36).get()) && PackageItem.isPackage(bag), "Fixed bag");
        helper.assertTrue(box.getComponentsPatch().equals(bag.getComponentsPatch()) && box != bag, "Independent metadata");
        helper.assertTrue(PackageItem.getContents(bag).getStackInSlot(0).getCount() == 3, "Contents preserved");
        for (int i = 0; i < BagSettings.LOGOS.size(); i++) {
            var settings = new BagSettings(2, 4, BagSettings.FIRST_DESIGN + i);
            settings.save(machine.getPersistentData());
            var rare = ShoppingBags.convert(machine, box);
            helper.assertTrue(rare.is(ShoppingBags.ITEMS.get(64 + i).get()), "Selected rare design");
            helper.assertTrue(box.getComponentsPatch().equals(rare.getComponentsPatch()), "Rare bag metadata");
        }
        helper.succeed();
    }

    @GameTest(template = "apparel_state", batch = "retail_setup")
    public static void pricesComeFromLiveRecipes(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipe = level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.parse("createapparel:glasses/black")).orElseThrow();
        var stack = recipe.value().getResultItem(level.registryAccess());
        var expected = com.rexhub.createapparel.commerce.Currency.current().price(new java.math.BigDecimal("1.875"), 1);
        helper.assertTrue(GarmentPrices.recommend(level, stack).orElseThrow() == expected, "Glass price");
        helper.succeed();
    }
}
