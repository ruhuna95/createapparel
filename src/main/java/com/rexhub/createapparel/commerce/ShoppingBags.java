package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.init.ModRegistries;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.box.PackageStyles;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.packager.repackager.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredHolder;
import java.util.*;

public final class ShoppingBags {
    public static final List<DeferredHolder<Item, Item>> ITEMS = new ArrayList<>();
    public static final String[] SIZES = {"small", "medium", "tall", "large"};
    public static final int[] WIDTH = {10, 12, 10, 12}, HEIGHT = {8, 10, 12, 12}, OFFSET = {18, 21, 22, 23};
    public static final DeferredHolder<Block, Block> BAGGER = ModRegistries.BLOCKS.register("bagger",
            () -> new PackagerBlock(properties()) {
                @Override public BlockEntityType<? extends PackagerBlockEntity> getBlockEntityType() { return ShoppingBags.NORMAL.get(); }
            });
    public static final DeferredHolder<Block, Block> RE_BAGGER = ModRegistries.BLOCKS.register("re_bagger",
            () -> new RepackagerBlock(properties()) {
                @Override public BlockEntityType<? extends PackagerBlockEntity> getBlockEntityType() { return ShoppingBags.REPACK.get(); }
            });
    public static final DeferredHolder<Item, Item> BAGGER_ITEM = ModRegistries.ITEMS.register("bagger", () -> new BlockItem(BAGGER.get(), new Item.Properties()));
    public static final DeferredHolder<Item, Item> RE_BAGGER_ITEM = ModRegistries.ITEMS.register("re_bagger", () -> new BlockItem(RE_BAGGER.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Bagger>> NORMAL = ModRegistries.BLOCK_ENTITY_TYPES.register("bagger",
            () -> BlockEntityType.Builder.of(Bagger::new, BAGGER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ReBagger>> REPACK = ModRegistries.BLOCK_ENTITY_TYPES.register("re_bagger",
            () -> BlockEntityType.Builder.of(ReBagger::new, RE_BAGGER.get()).build(null));

    static {
        for (int size = 0; size < 4; size++)
            for (var color : DyeColor.values()) register(size, SIZES[size] + "_" + color.getName(), false);
        for (String name : BagSettings.LOGOS) register(1, "rare_" + name, true);
    }

    private ShoppingBags() {}
    public static void bootstrap() {}
    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion().strength(3);
    }

    private static void register(int size, String name, boolean rare) {
        String key = "shopping_bag_" + name;
        ITEMS.add(ModRegistries.ITEMS.register(key, () -> new Bag(key, new PackageStyles.PackageStyle(
                name, WIDTH[size], HEIGHT[size], OFFSET[size], rare))));
    }

    public static final class Bag extends PackageItem {
        private final String key;
        Bag(String key, PackageStyles.PackageStyle style) {
            super(new Item.Properties().stacksTo(1), style);
            this.key = key;
            PackageStyles.ALL_BOXES.remove(this);
            PackageStyles.STANDARD_BOXES.remove(this);
            PackageStyles.RARE_BOXES.remove(this);
        }
        @Override public String getDescriptionId() { return "item.createapparel." + key; }
    }

    public static ItemStack convert(PackagerBlockEntity machine, ItemStack box) {
        if (!(machine instanceof Bagger || machine instanceof ReBagger) || box.isEmpty() || machine.getLevel() == null) return box;
        int id = BagSettings.load(machine.getPersistentData()).choose(machine.getLevel().random::nextInt);
        var result = new ItemStack(ITEMS.get(id).get(), box.getCount());
        result.applyComponents(box.getComponentsPatch());
        return result;
    }

    public static final class Bagger extends PackagerBlockEntity {
        public Bagger(BlockPos pos, BlockState state) { super(NORMAL.get(), pos, state); }
    }

    public static final class ReBagger extends RepackagerBlockEntity {
        public ReBagger(BlockPos pos, BlockState state) {
            super(REPACK.get(), pos, state);
            repackageHelper = new PackageRepackageHelper() {
                @Override public List<com.simibubi.create.content.logistics.BigItemStack> repack(int orderId, net.minecraft.util.RandomSource random) {
                    var boxes = super.repack(orderId, random);
                    for (var box : boxes) box.stack = convert(ReBagger.this, box.stack);
                    return boxes;
                }
            };
        }
    }
}
