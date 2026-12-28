package com.rexhub.createapparel.gametest;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.apparel.ApparelInventory;
import com.rexhub.createapparel.apparel.ArmorVisibilitySlot;
import com.rexhub.createapparel.garment.GarmentData;
import com.rexhub.createapparel.garment.GarmentDefinitionManager;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.init.ModItems;
import com.rexhub.createapparel.network.ApparelInventorySyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateApparel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ApparelInventoryGameTests {
    private ApparelInventoryGameTests() {
    }

    @GameTest(template = "apparel_state", batch = "apparel_state")
    public static void armorVisibilityLifecycle(GameTestHelper helper) {
        var inventory = new ApparelInventory();
        var shirt = new ItemStack(ModItems.SHIRT_LONGSLEEVES.get());
        inventory.setStackInSlot(GarmentSlot.TOP.ordinal(), shirt);
        inventory.setForceSkin(true);
        var old = inventory.serializeNBT(com.rexhub.createapparel.TestRegistries.lookup());
        old.remove("ArmorVisibility");
        for (boolean forced : new boolean[]{true, false}) {
            old.putBoolean("ForceHideArmor", forced);
            inventory.setArmorVisibility(ArmorVisibilitySlot.HELMET, true);
            inventory.deserializeNBT(com.rexhub.createapparel.TestRegistries.lookup(), old);
            helper.assertTrue(inventory.armorVisibility() == 0 && inventory.forceSkin(), "Legacy armor default");
            helper.assertTrue(ItemStack.matches(inventory.getStack(GarmentSlot.TOP), shirt), "Migration keeps garments");
        }
        var copy = new ApparelInventory();
        for (int mask = 0; mask <= ArmorVisibilitySlot.ALL; mask++) {
            for (var part : ArmorVisibilitySlot.values()) inventory.setArmorVisibility(part, part.visible(mask));
            var saved = inventory.serializeNBT(com.rexhub.createapparel.TestRegistries.lookup());
            helper.assertTrue(!saved.contains("ForceHideArmor"), "Obsolete override must not be saved");
            saved.putBoolean("ForceHideArmor", true);
            inventory.deserializeNBT(com.rexhub.createapparel.TestRegistries.lookup(), saved);
            copy.copyFrom(inventory);
            copy.removeAll();
            helper.assertTrue(copy.armorVisibility() == mask && copy.forceSkin(), "Clone and unequip keep settings");
            copy.setStackInSlot(GarmentSlot.TOP.ordinal(), shirt.copy());
            helper.assertTrue(copy.armorVisibility() == mask, "Re-equipping keeps settings");
        }
        helper.succeed();
    }

    @GameTest(template = "apparel_state", batch = "apparel_state")
    public static void equippedStyleLifecycle(GameTestHelper helper) {
        ApparelInventory inventory = new ApparelInventory();
        ItemStack shirt = new ItemStack(ModItems.SHIRT_LONGSLEEVES.get());
        var definition = GarmentDefinitionManager.get(ResourceLocation.fromNamespaceAndPath(CreateApparel.MOD_ID, "shirt_longsleeves")).orElseThrow();
        var data = new GarmentData(com.rexhub.createapparel.material.FabricMaterial.SILK, "stripe",
                com.rexhub.createapparel.material.FabricColor.BLUE,
                java.util.Optional.of(com.rexhub.createapparel.material.FabricColor.RED),
                java.util.Optional.of(com.rexhub.createapparel.material.FabricColor.YELLOW));
        data.write(shirt);
        var legacyRoot = com.rexhub.createapparel.item.ItemData.readOrEmpty(shirt);
        var legacy = legacyRoot.getCompound(GarmentData.TAG_NAME);
        var styles = new net.minecraft.nbt.CompoundTag();
        styles.putString("sleeves", "unknown_legacy_value");
        legacy.put("style", styles);
        legacyRoot.put(GarmentData.TAG_NAME, legacy);
        com.rexhub.createapparel.item.ItemData.write(shirt, legacyRoot);
        helper.assertTrue(data.equals(GarmentData.fromStack(shirt, definition)), "Legacy style must not affect item data");
        data.write(shirt);
        helper.assertTrue(!com.rexhub.createapparel.item.ItemData.readOrEmpty(shirt).getCompound(GarmentData.TAG_NAME).contains("style"), "Item write must omit style");
        inventory.setChangeListener(() -> {
            for (GarmentSlot slot : GarmentSlot.values()) {
                helper.assertTrue(inventory.getStack(slot).isEmpty() == !inventory.copyStyles().containsKey(slot),
                        "Listeners must see initialized or cleared style state");
            }
        });
        inventory.insertItem(GarmentSlot.TOP.ordinal(), shirt, true);
        helper.assertTrue(inventory.copyStyles().isEmpty(), "Simulated insertion must not initialize styles");
        inventory.insertItem(GarmentSlot.TOP.ordinal(), shirt, false);
        helper.assertTrue("normal".equals(inventory.styleState(GarmentSlot.TOP).styles().get("sleeves")), "Equip defaults");
        helper.assertTrue(inventory.setStyle(GarmentSlot.TOP, "sleeves", "rolled"), "Select rolled");
        inventory.setArmorVisibility(ArmorVisibilitySlot.CHESTPLATE, true);
        var saved = inventory.serializeNBT(com.rexhub.createapparel.TestRegistries.lookup());
        ApparelInventory restored = new ApparelInventory();
        restored.deserializeNBT(com.rexhub.createapparel.TestRegistries.lookup(), saved);
        helper.assertTrue(restored.copyStyles().equals(inventory.copyStyles()), "Load saved equipped styles after stacks");
        var legacyInventory = saved.copy();
        legacyInventory.remove("ApparelStyles");
        restored.deserializeNBT(com.rexhub.createapparel.TestRegistries.lookup(), legacyInventory);
        helper.assertTrue("normal".equals(restored.styleState(GarmentSlot.TOP).styles().get("sleeves")), "Legacy inventory initializes defaults");
        restored.copyFrom(inventory);
        helper.assertTrue(restored.copyStyles().equals(inventory.copyStyles()), "Clone keeps equipped styles");
        net.minecraft.network.RegistryFriendlyByteBuf buffer = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(), com.rexhub.createapparel.TestRegistries.lookup(), net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        try {
            new ApparelInventorySyncPacket(1, inventory.copyContents(), inventory.copyStyles(), false, inventory.armorVisibility(),
                    inventory.armProfile(), inventory.chestProfile(), inventory.skinTone()).encode(buffer);
            var packet = ApparelInventorySyncPacket.decode(buffer);
            helper.assertTrue(packet.armorVisibility() == 2, "Packet armor visibility round trip");
            helper.assertTrue(packet.styles().equals(inventory.copyStyles()), "Packet style round trip");
            helper.assertTrue(ItemStack.matches(packet.contents().get(GarmentSlot.TOP.ordinal()), shirt), "Packet item round trip");
        } finally {
            buffer.release();
        }
        inventory.extractItem(GarmentSlot.TOP.ordinal(), 1, true);
        helper.assertTrue("rolled".equals(inventory.styleState(GarmentSlot.TOP).styles().get("sleeves")), "Simulated removal retains styles");
        ItemStack removed = inventory.extractItem(GarmentSlot.TOP.ordinal(), 1, false);
        helper.assertTrue(inventory.copyStyles().isEmpty(), "Removal clears styles");
        inventory.setStackInSlot(GarmentSlot.TOP.ordinal(), removed);
        helper.assertTrue("normal".equals(inventory.styleState(GarmentSlot.TOP).styles().get("sleeves")), "Re-equip resets styles");
        inventory.setStyle(GarmentSlot.TOP, "sleeves", "rolled");
        inventory.setStackInSlot(GarmentSlot.TOP.ordinal(), shirt.copy());
        helper.assertTrue("normal".equals(inventory.styleState(GarmentSlot.TOP).styles().get("sleeves")), "Replacement resets styles");
        inventory.removeAll();
        helper.assertTrue(inventory.copyStyles().isEmpty(), "Clear removes all styles");
        helper.succeed();
    }

    @GameTest(template = "apparel_state", batch = "apparel_state")
    public static void slotConstraintsAndSuggestions(GameTestHelper helper) {
        ApparelInventory inventory = new ApparelInventory();
        ItemStack shirt = new ItemStack(ModItems.SHIRT_LONGSLEEVES.get());
        ItemStack blouse = new ItemStack(ModItems.BLOUSE_ROUND.get());
        helper.assertTrue(inventory.isItemValid(GarmentSlot.TOP.ordinal(), shirt), "Shirt permits TOP");
        helper.assertTrue(inventory.isItemValid(GarmentSlot.OUTER.ordinal(), shirt), "Shirt permits OUTER");
        helper.assertTrue(!inventory.isItemValid(GarmentSlot.OUTER.ordinal(), blouse), "Blouse remains TOP only");
        inventory.setStackInSlot(GarmentSlot.TOP.ordinal(), shirt.copy());
        inventory.setStyle(GarmentSlot.TOP, "sleeves", "rolled");
        inventory.setStackInSlot(GarmentSlot.OUTER.ordinal(), shirt.copy());
        helper.assertTrue(inventory.styleState(GarmentSlot.OUTER).styles().keySet().equals(java.util.Set.of("sleeves")), "OUTER initializes sleeves only");
        helper.assertTrue(!inventory.setStyle(GarmentSlot.OUTER, "tuck", "tucked"), "OUTER rejects tuck");
        helper.assertTrue(!inventory.setStyle(GarmentSlot.OUTER, "open", "opened"), "OUTER rejects open");
        helper.assertTrue("normal".equals(inventory.styleState(GarmentSlot.TOP).styles().get("sleeves")), "OUTER normalizes TOP");
        helper.assertTrue(!inventory.setStyle(GarmentSlot.TOP, "sleeves", "rolled"), "Forbidden style rejected");
        helper.assertTrue(inventory.setStyle(GarmentSlot.OUTER, "sleeves", "rolled"), "Slot styles are independent");
        ApparelInventory loaded = new ApparelInventory();
        loaded.deserializeNBT(com.rexhub.createapparel.TestRegistries.lookup(), inventory.serializeNBT(com.rexhub.createapparel.TestRegistries.lookup()));
        helper.assertTrue(loaded.copyStyles().equals(inventory.copyStyles()), "Multiple slot styles survive load");
        var stale = loaded.serializeNBT(com.rexhub.createapparel.TestRegistries.lookup());
        stale.getCompound("ApparelStyles").getCompound("top").putString("sleeves", "rolled");
        stale.getCompound("ApparelStyles").getCompound("outer").putString("tuck", "tucked");
        stale.getCompound("ApparelStyles").getCompound("outer").putString("open", "opened");
        loaded.deserializeNBT(com.rexhub.createapparel.TestRegistries.lookup(), stale);
        helper.assertTrue(loaded.styleState(GarmentSlot.OUTER).styles().equals(java.util.Map.of("sleeves", "rolled")), "Load drops obsolete OUTER styles");
        helper.assertTrue("normal".equals(loaded.styleState(GarmentSlot.TOP).styles().get("sleeves")), "Load reconciles constraints last");
        loaded.extractItem(GarmentSlot.OUTER.ordinal(), 1, false);
        helper.assertTrue("normal".equals(loaded.styleState(GarmentSlot.TOP).styles().get("sleeves")), "Removing OUTER does not restore rolled");
        var dispatcher = helper.getLevel().getServer().getCommands().getDispatcher();
        var source = helper.getLevel().getServer().createCommandSourceStack();
        for (String name : java.util.List.of("shirt_longsleeves", "blouse_round", "unknown_garment")) {
            var parsed = dispatcher.parse("createapparel garment @a createapparel:" + name + " cotton white ", source);
            var suggestions = dispatcher.getCompletionSuggestions(parsed).join().getList().stream()
                    .map(com.mojang.brigadier.suggestion.Suggestion::getText).collect(java.util.stream.Collectors.toSet());
            var expected = name.equals("shirt_longsleeves")
                    ? java.util.Set.of("plain", "stripe", "tartan_check", "gingham_check", "contrast_collar", "two_tone_lr", "contrast_cuff")
                    : name.equals("blouse_round")
                    ? java.util.Set.of("plain", "stripe", "polka_dot") : java.util.Set.of();
            helper.assertTrue(expected.equals(suggestions), "Scoped design suggestions: " + name + " " + suggestions);
        }
        helper.succeed();
    }
}
