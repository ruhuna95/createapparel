package com.rexhub.createapparel.client.apparel;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rexhub.createapparel.apparel.ApparelBodyMode;
import com.rexhub.createapparel.apparel.ArmProfile;
import com.rexhub.createapparel.apparel.ArmorVisibilitySlot;
import com.rexhub.createapparel.apparel.ChestProfile;
import com.rexhub.createapparel.apparel.SkinTone;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.armor.BacktankArmorLayer;
import com.simibubi.create.content.equipment.armor.BacktankUtil;
import com.simibubi.create.content.equipment.goggles.GogglesItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class ArmorSnapshotChecks {
    private ArmorSnapshotChecks() {
    }

    public static void verify() {
        var garments = new EnumMap<GarmentSlot, ItemStack>(GarmentSlot.class);
        for (var entry : BuiltInRegistries.ITEM.entrySet()) {
            ClientGarmentAssets.getDefinition(entry.getKey().location()).ifPresent(definition -> {
                for (var slot : definition.allowedSlots()) garments.putIfAbsent(slot, new ItemStack(entry.getValue()));
            });
        }
        var contents = new ArrayList<>(Collections.nCopies(GarmentSlot.values().length, ItemStack.EMPTY));
        check(contents, false, false);
        check(contents, false, true);
        checkLayers(contents);
        for (var slot : GarmentSlot.values()) {
            if (!garments.containsKey(slot)) throw new AssertionError("No garment for " + slot);
            contents.set(slot.ordinal(), garments.get(slot));
            check(contents, true, false);
            contents.set(slot.ordinal(), ItemStack.EMPTY);
        }
        contents.set(GarmentSlot.HEAD.ordinal(), garments.get(GarmentSlot.HEAD));
        contents.set(GarmentSlot.TOP.ordinal(), garments.get(GarmentSlot.TOP));
        check(contents, true, false);
        contents.set(GarmentSlot.TOP.ordinal(), ItemStack.EMPTY);
        check(contents, true, false);
        checkLayers(contents);
    }

    private static void checkLayers(List<ItemStack> contents) {
        var mc = Minecraft.getInstance();
        var player = new RemotePlayer(mc.level, mc.player.getGameProfile());
        var dispatcher = mc.getEntityRenderDispatcher();
        var renderer = (PlayerRenderer) dispatcher.getRenderer(player);
        var head = new CustomHeadLayer<>(renderer, mc.getEntityModels(), dispatcher.getItemInHandRenderer());
        var wings = new ElytraLayer<>(renderer, mc.getEntityModels());
        var tank = new BacktankArmorLayer<>(renderer);
        boolean wearing = !contents.get(GarmentSlot.HEAD.ordinal()).isEmpty();
        player.setItemSlot(EquipmentSlot.HEAD, AllItems.GOGGLES.asStack());
        for (int mask = 0; mask < 4; mask++) {
            var snapshot = new ApparelRenderSnapshot(player.getId(), 1, contents, Map.of(), false, mask,
                    ArmProfile.CLASSIC, ChestProfile.FLAT, SkinTone.NATURAL);
            boolean showHead = !wearing || (mask & 1) != 0;
            boolean showChest = !wearing || (mask & 2) != 0;
            ClientApparelInventories.withPreview(snapshot, () -> {
                checkLayer(head, player, showHead);
                if (!GogglesItem.isWearingGoggles(player)) throw new AssertionError("Goggles detection");
                var elytra = new ItemStack(Items.ELYTRA);
                player.setItemSlot(EquipmentSlot.CHEST, elytra);
                checkLayer(wings, player, showChest);
                if (!player.getItemBySlot(EquipmentSlot.CHEST).canElytraFly(player)) throw new AssertionError("Flight");
                for (var stack : List.of(AllItems.COPPER_BACKTANK.asStack(), AllItems.NETHERITE_BACKTANK.asStack())) {
                    stack.set(com.simibubi.create.AllDataComponents.BACKTANK_AIR, 10);
                    player.setItemSlot(EquipmentSlot.CHEST, stack);
                    checkLayer(tank, player, showChest);
                    if (!BacktankUtil.getAllWithAir(player).contains(stack)) throw new AssertionError("Air source");
                }
            });
        }
    }

    private static void checkLayer(RenderLayer<AbstractClientPlayer, ?> layer, AbstractClientPlayer player,
                                   boolean visible) {
        var buffers = new java.util.ArrayList<BufferBuilder>();
        var storage = new java.util.ArrayList<com.mojang.blaze3d.vertex.ByteBufferBuilder>();
        boolean rendered = false;
        try {
            layer.render(new PoseStack(), type -> {
                var memory = new com.mojang.blaze3d.vertex.ByteBufferBuilder(65536);
                storage.add(memory);
                var buffer = new BufferBuilder(memory, type.mode(), type.format());
                buffers.add(buffer);
                return buffer;
            }, LightTexture.FULL_BRIGHT, player, 0, 0, 0, 0, 0, 0);
            for (var vertices : buffers) {
                try (var result = vertices.build()) {
                    rendered |= result != null;
                }
            }
        } finally {
            storage.forEach(com.mojang.blaze3d.vertex.ByteBufferBuilder::close);
        }
        if (rendered != visible) throw new AssertionError(layer.getClass() + " expected visible=" + visible);
    }

    private static void check(List<ItemStack> contents, boolean wearing, boolean forceSkin) {
        for (int mask = 0; mask < 16; mask++) {
            var snapshot = new ApparelRenderSnapshot(1, 1, contents, Map.of(), forceSkin, mask,
                    ArmProfile.CLASSIC, ChestProfile.FLAT, SkinTone.NATURAL);
            if (snapshot.wearingGarments() != wearing || snapshot.bodyMode() != (forceSkin || ApparelBodyMode.isActive(contents))) {
                throw new AssertionError("Garment presence and body mode must be independent");
            }
            for (var part : ArmorVisibilitySlot.values()) {
                if (snapshot.armorHidden(part.equipmentSlot()) != (wearing && !part.visible(mask))) {
                    throw new AssertionError("Incorrect armor visibility " + part + " mask " + mask);
                }
            }
        }
    }
}
