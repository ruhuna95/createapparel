package com.rexhub.createapparel.release;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.init.ModBlocks;
import com.rexhub.createapparel.init.ModEntities;
import com.rexhub.createapparel.init.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.minecraft.core.registries.BuiltInRegistries;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@net.neoforged.fml.common.Mod("apparel_migration_probe")
public final class ReleaseMigration {
    public ReleaseMigration() {
        this(System.getProperty("apparel.migration.stage"));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(this::tick);
    }

    static final BlockPos MACHINE = new BlockPos(7, -60, 7);
    static final BlockPos STATION = MACHINE.east(2);
    static final BlockPos STOCK = MACHINE.north();
    static final BlockPos MANUAL = MACHINE.north(4);
    static final AABB AREA = new AABB(MACHINE).inflate(25);
    static final UUID BUYER = new UUID(259, 11);
    static final UUID MODEL = new UUID(259, 12);
    private final String stage;
    private int ticks;
    private boolean stopped;

    ReleaseMigration(String stage) {
        this.stage = stage;
        require(Files.isRegularFile(Path.of("migration-test-only")), "Isolated migration directory required");
        var version = ModList.get().getModContainerById("createapparel").orElseThrow().getModInfo().getVersion().toString();
        require(version.equals(stage.equals("legacy") ? "0.1.1" : "0.2.0"), version);
    }

    void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (stopped) return;
        var level = event.getServer().overworld();
        try {
            if (++ticks == 1) level.setChunkForced(0, 0, true);
            if (ticks < 60) return;
            require(ticks < 800, "Transaction timeout");
            if (stage.equals("legacy")) {
                if (ticks == 60) create(level);
                if (ticks < 100) return;
                verify(level, true, false);
            } else if (!MigratedShop.tick(level, stage, ticks - 60)) return;
            LogUtils.getLogger().info("MIGRATION_OK {} tick={} buyer={}", stage, ticks, BUYER);
        } catch (Throwable failure) {
            LogUtils.getLogger().error("MIGRATION_FAILED " + stage + " tick=" + ticks, failure);
        }
        stopped = true;
        event.getServer().halt(false);
    }

    static ItemStack shirt() {
        var stack = new ItemStack(ModItems.T_SHIRT.get());
        var data = new net.minecraft.nbt.CompoundTag();
        data.putString("material", "cotton");
        data.putString("design", "plain");
        data.putString("primary_color", "blue");
        com.rexhub.createapparel.item.ItemData.update(stack, tag -> tag.put("GarmentData", data));
        return stack;
    }

    private static void create(ServerLevel level) throws ReflectiveOperationException {
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        for (int x = -6; x <= 7; x++) for (int z = -6; z <= 7; z++)
            level.setBlockAndUpdate(MACHINE.offset(x, -1, z), Blocks.STONE.defaultBlockState());
        var register = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("createapparel:cash_register"));
        level.setBlockAndUpdate(STATION, register.defaultBlockState());
        level.setBlockAndUpdate(STOCK, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(STOCK);
        chest.setItem(0, new ItemStack(Items.EMERALD, 17));
        chest.setItem(1, new ItemStack(register));
        chest.setItem(2, shirt());
        chest.setItem(3, shirt());
        chest.setItem(4, new ItemStack(ModItems.CLOTHING_RACK.get()));
        chest.setItem(5, new ItemStack(ModItems.FULL_MANNEQUIN_WHITE_CLASSIC.get()));

        var rack = ModBlocks.CLOTHING_RACK.get().defaultBlockState();
        level.setBlockAndUpdate(MANUAL, rack);
        level.setBlockAndUpdate(MANUAL.above(), rack.setValue(ClothingRackBlock.HALF, DoubleBlockHalf.UPPER));
        var display = (ClothingRackBlockEntity) level.getBlockEntity(MANUAL);
        require(display.insert(1, new ItemStack(ModItems.T_SHIRT_V_NECK.get()), false), "Insert manual rack");
        var mannequin = ModEntities.mannequins().get(com.rexhub.createapparel.entity.MannequinVariant.FULL_WHITE_CLASSIC).get().create(level);
        mannequin.setUUID(MODEL);
        mannequin.moveTo(Vec3.atBottomCenterOf(MANUAL.east(2)));
        mannequin.mannequinState().loadout().setStackInSlot(GarmentSlot.TOP.ordinal(), new ItemStack(ModItems.T_SHIRT_LONGSLEEVES.get()));
        require(level.addFreshEntity(mannequin), "Spawn mannequin");
        var citizen = ModEntities.CITIZEN.get().create(level);
        citizen.setUUID(BUYER);
        citizen.moveTo(Vec3.atBottomCenterOf(MACHINE.west(2).south(3)));
        citizen.setNoAi(true);
        citizen.setPersistenceRequired();
        var clothes = citizen.citizenState().loadout();
        clothes.setStackInSlot(GarmentSlot.TOP.ordinal(), new ItemStack(ModItems.T_SHIRT_U_NECK.get()));
        clothes.setStackInSlot(GarmentSlot.BOTTOM.ordinal(), new ItemStack(ModItems.DENIM_PANTS.get()));
        require(level.addFreshEntity(citizen), "Spawn citizen");

        // These methods exist only in the published legacy JAR.
        var counter = level.getBlockEntity(STATION);
        var type = counter.getClass();
        require(Boolean.TRUE.equals(type.getMethod("linkStorage", BlockPos.class).invoke(counter, STOCK)), "Link chest");
        require(java.util.List.of(STOCK).equals(type.getMethod("linkedStoragePositions").invoke(counter)), "Linked storage");
        var origin = (PurchasedRegisterRef) type.getMethod("reference").invoke(counter);
        citizen.citizenState().fashion().purchased(GarmentSlot.TOP, origin);
        LogUtils.getLogger().info("MIGRATION_LINK stock={} oldOrigin={}", STOCK, origin);
    }

    static void verify(ServerLevel level, boolean legacy, boolean purchased) {
        var chest = (ChestBlockEntity) level.getBlockEntity(STOCK);
        if (!purchased) {
            var citizen = (Citizen) level.getEntity(BUYER);
            var origin = citizen.citizenState().fashion().purchasedRegister(GarmentSlot.TOP);
            require(legacy == (origin != null), "Unexpected legacy receipt " + origin);
            if (legacy) {
                var register = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("createapparel:cash_register"));
                require(!level.isEmptyBlock(STATION) && level.getBlockState(STATION).is(register)
                        && level.getBlockEntity(STATION) != null && chest.getItem(1).is(register.asItem()), "Legacy register");
            } else require(level.isEmptyBlock(STATION) && level.getBlockEntity(STATION) == null, "Stale register");
            require(chest.getItem(4).is(ModItems.CLOTHING_RACK.get())
                    && chest.getItem(5).is(ModItems.FULL_MANNEQUIN_WHITE_CLASSIC.get()), "Equipment");
        }
        int shirts = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            var item = chest.getItem(i);
            if (i == 0) require(item.is(Items.EMERALD) && item.getCount() == 17, "Old funds");
            else if (i == 2 || i == 3) {
                require(item.isEmpty() || ItemStack.matches(item, shirt()), "Stock item");
                shirts += item.getCount();
            } else if (i == 1 && legacy || !purchased && (i == 4 || i == 5)) require(item.getCount() == 1, "Equipment count");
            else require(item.isEmpty(), "Unexpected inventory " + item);
        }
        require(shirts == (purchased ? 1 : 2), "Stock " + shirts);
        var rack = (ClothingRackBlockEntity) level.getBlockEntity(MANUAL);
        for (int i = 0; i < 4; i++) require(i == 1 ? rack.garment(i).is(ModItems.T_SHIRT_V_NECK.get())
                && rack.garment(i).getCount() == 1 : rack.garment(i).isEmpty(), "Manual rack " + i);
        var model = (Mannequin) level.getEntity(MODEL);
        require(model.mannequinState().loadout().getStack(GarmentSlot.TOP).is(ModItems.T_SHIRT_LONGSLEEVES.get()), "Manual mannequin");
        var clothes = ((Citizen) level.getEntity(BUYER)).citizenState().loadout();
        require((purchased ? ItemStack.matches(clothes.getStack(GarmentSlot.TOP), shirt())
                : clothes.getStack(GarmentSlot.TOP).is(ModItems.T_SHIRT_U_NECK.get()))
                && clothes.getStack(GarmentSlot.BOTTOM).is(ModItems.DENIM_PANTS.get()), "Buyer outfit " + clothes.serializeNBT(level.registryAccess()));
        int expected = purchased ? 2 : 1;
        require(level.getEntitiesOfClass(Citizen.class, AREA).size() == expected
                && level.getEntitiesOfClass(Mannequin.class, AREA).size() == expected
                && level.getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "Entity count or drops");
        LogUtils.getLogger().info("MIGRATION_STATE legacy={} purchased={} stock={} emeralds=17 clothes={} rack={} mannequin={}",
                legacy, purchased, shirts, clothes.serializeNBT(level.registryAccess()), rack.garment(1), model.mannequinState().loadout().getStack(GarmentSlot.TOP));
    }

    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
