package com.rexhub.createapparel.client.advertisement;

import com.rexhub.createapparel.commerce.SalesDisplay;
import com.rexhub.createapparel.commerce.ShopInteraction;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.init.ModBlocks;
import com.rexhub.createapparel.init.ModMirrors;
import com.rexhub.createapparel.init.ModEntities;
import com.rexhub.createapparel.init.ModItems;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

final class CommerceClientFixture {
    static ShopInteraction.Open create(ServerLevel level) {
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        var model = Objects.requireNonNull(ModEntities.FULL_MANNEQUIN_WHITE_CLASSIC.get().create(level));
        model.setPos(player.position().add(2, 0, 0));
        var loadout = model.mannequinState().loadout();
        var data = new CompoundTag();
        data.putUUID("Display", model.getUUID());
        data.putUUID("Owner", player.getUUID());
        data.putUUID("Network", UUID.randomUUID());
        data.putString("Dimension", level.dimension().location().toString());
        var lines = new ListTag();
        for (var item : List.of(ModItems.GLASSES, ModItems.T_SHIRT, ModItems.PLEATED_SKIRT_MINI, ModItems.SNEAKERS, ModItems.BACKPACK)) {
            var sample = item.get().getDefaultInstance();
            var slot = loadout.resolveEmptySlot(sample).orElseThrow();
            loadout.setStackInSlot(slot.ordinal(), sample);
            var line = new CompoundTag();
            line.putInt("Slot", slot.ordinal());
            line.put("Sample", sample.save(net.minecraft.client.Minecraft.getInstance().level.registryAccess()));
            line.put("Price", new ItemStack(Items.EMERALD).save(net.minecraft.client.Minecraft.getInstance().level.registryAccess()));
            line.putInt("Amount", 2 + lines.size());
            lines.add(line);
        }
        data.put("Lines", lines);
        var tag = new CompoundTag();
        tag.put(SalesDisplay.KEY, data);
        var display = model.mannequinState().display();
        display.read(tag);
        model.syncState();
        level.addFreshEntity(model);
        return new ShopInteraction.Open(display.offers(model.registryAccess(), model.blockPosition()).get(0).source().save(), true, false);
    }

    static void mirror(ServerLevel level) {
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ShoppingBags.ITEMS.get(50).get().getDefaultInstance());
        player.connection.teleport(0.5, -60, 40, 0, 9);
        for (int x = -1; x <= 1; x++)
            for (int y = -60; y < -57; y++)
                level.setBlockAndUpdate(new BlockPos(x, y, 42), ModMirrors.MIRROR_BLOCK.get().defaultBlockState());
    }

    static void rack(ServerLevel level) {
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        player.connection.teleport(8.875, -60, 40, 0, 8);
        var pos = new BlockPos(8, -60, 43);
        var state = ModBlocks.CLOTHING_RACK.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        level.setBlockAndUpdate(pos.above(), state.setValue(ClothingRackBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        var rack = (ClothingRackBlockEntity) Objects.requireNonNull(level.getBlockEntity(pos));
        var tag = new CompoundTag();
        var data = new CompoundTag();
        data.putUUID("Display", UUID.randomUUID());
        data.putUUID("Owner", player.getUUID());
        data.putUUID("Network", UUID.randomUUID());
        data.putString("Dimension", level.dimension().location().toString());
        var lines = new ListTag();
        var line = new CompoundTag();
        line.put("Sample", ModItems.T_SHIRT.get().getDefaultInstance().save(net.minecraft.client.Minecraft.getInstance().level.registryAccess()));
        line.put("Price", new ItemStack(Items.EMERALD).save(net.minecraft.client.Minecraft.getInstance().level.registryAccess()));
        line.putInt("Amount", 3);
        lines.add(line);
        data.put("Lines", lines);
        tag.put(SalesDisplay.KEY, data);
        rack.display().read(tag);
        rack.sync();
    }

    static void showcase(ServerLevel level) {
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, ItemStack.EMPTY);
        level.setBlockAndUpdate(new BlockPos(0, -60, 17), Blocks.SMOOTH_STONE.defaultBlockState());
        player.connection.teleport(0.5, -59, 17.8, 0, 18);
        var machines = List.of(ShoppingBags.RE_BAGGER.get(), ShoppingBags.BAGGER.get(), AllBlocks.PACKAGER.get(),
                ShoppingBags.RE_BAGGER.get(), ShoppingBags.BAGGER.get());
        for (int i = 0; i < machines.size(); i++) {
            var pos = new BlockPos(2 - i, -58, 21);
            level.setBlockAndUpdate(pos.below(2), Blocks.SMOOTH_STONE.defaultBlockState());
            level.setBlockAndUpdate(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState());
            var facing = i == 0 ? Direction.UP : Direction.NORTH;
            level.setBlockAndUpdate(pos, machines.get(i).defaultBlockState().setValue(PackagerBlock.FACING, facing));
            if (i >= 3 && level.getBlockEntity(pos) instanceof PackagerBlockEntity machine) {
                machine.heldBox = ShoppingBags.ITEMS.get(i == 3 ? 30 : 52).get().getDefaultInstance();
                machine.animationInward = false;
                machine.notifyUpdate();
            }
        }
        int[] samples = {6, 27, 36, 62, 64};
        for (int i = 0; i < samples.length; i++) {
            var pos = new BlockPos(2 - i, -60, 20);
            level.setBlockAndUpdate(pos, Blocks.QUARTZ_BLOCK.defaultBlockState());
            var stack = ShoppingBags.ITEMS.get(samples[i]).get().getDefaultInstance();
            var bag = PackageEntity.fromItemStack(level, Vec3.atBottomCenterOf(pos.above()), stack);
            bag.setYRot(i % 2 == 0 ? 0 : 40);
            level.addFreshEntity(bag);
        }
    }

    static Screen catalog() {
        var samples = ShoppingBags.ITEMS.stream().map(item -> item.get().getDefaultInstance()).toList();
        var machines = List.of(AllBlocks.PACKAGER.asStack(), ShoppingBags.BAGGER_ITEM.get().getDefaultInstance(),
                AllBlocks.REPACKAGER.asStack(), ShoppingBags.RE_BAGGER_ITEM.get().getDefaultInstance());
        return new Screen(Component.empty()) {
            @Override
            public void render(GuiGraphics gui, int mouseX, int mouseY, float partial) {
                gui.fill(0, 0, width, height, 0xFF56585F);
                gui.pose().pushPose();
                gui.pose().translate(width / 2f - 302, height / 2f - 138, 0);
                gui.pose().scale(2, 2, 1);
                for (int i = 0; i < samples.size(); i++) {
                    gui.renderItem(samples.get(i), i % 16 * 19, i / 16 * 23);
                }
                for (int i = 0; i < machines.size(); i++) gui.renderItem(machines.get(i), 224 + i * 20, 92);
                gui.pose().popPose();
                for (int i = 0; i < 16; i++) gui.renderItem(samples.get(16 + i), width / 2 - 152 + i * 19, height / 2 + 110);
            }
        };
    }
}
