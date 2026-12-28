package com.rexhub.createapparel.data.server;

import com.rexhub.createapparel.init.ModBlocks;
import com.rexhub.createapparel.init.ModItems;
import com.rexhub.createapparel.init.ModRegistries;
import net.minecraft.advancements.critereon.StatePropertiesPredicate;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;
import net.minecraft.world.level.storage.loot.providers.number.BinomialDistributionGenerator;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.neoforged.neoforge.registries.DeferredHolder;

import com.rexhub.createapparel.commerce.ShoppingBags;
import java.util.Set;

public final class ModBlockLootSubProvider extends BlockLootSubProvider {
    public ModBlockLootSubProvider(net.minecraft.core.HolderLookup.Provider registries) {
        super(Set.of(), FeatureFlags.REGISTRY.allFlags(), registries);
    }

    @Override
    protected void generate() {
        dropSelf(com.rexhub.createapparel.advertisement.AdvertisementRegistries.SIGNAGE_BROADCASTER.get());
        dropSelf(com.rexhub.createapparel.advertisement.AdvertisementRegistries.BILLBOARD_PANEL.get());
        dropSelf(com.rexhub.createapparel.advertisement.AdvertisementRegistries.SIGNAGE_PANEL.get());
        dropSelf(com.rexhub.createapparel.advertisement.AdvertisementRegistries.POSTER.get());
        add(ModBlocks.CITIZEN_GAUGE.get(), net.minecraft.world.level.storage.loot.LootTable.lootTable().withPool(
                net.minecraft.world.level.storage.loot.LootPool.lootPool().setRolls(net.minecraft.world.level.storage.loot.providers.number.ConstantValue.exactly(1))
                        .add(net.minecraft.world.level.storage.loot.entries.DynamicLoot.dynamicEntry(
                                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createapparel", "gauge_panels")))));
        for (var mirror : com.rexhub.createapparel.init.ModMirrors.BLOCKS) {
            var block = mirror.get();
            if (block instanceof com.rexhub.createapparel.block.MirroredDoorBlock
                    || block instanceof com.rexhub.createapparel.block.MirrorFurnitureBlock furniture
                    && furniture.kind() == com.rexhub.createapparel.block.MirrorFurnitureBlock.Kind.FULL_LENGTH) {
                add(block, createDoorTable(block));
            } else dropSelf(block);
        }
        addCropDrops(ModBlocks.COTTON_CROP.get(), ModItems.COTTON_BOLL.get(), ModItems.COTTON_SEEDS.get());
        addCropDrops(ModBlocks.FLAX_CROP.get(), ModItems.FLAX.get(), ModItems.FLAX_SEEDS.get());
        addCropDrops(ModBlocks.HEMP_CROP.get(), ModItems.HEMP.get(), ModItems.HEMP_SEEDS.get());
        dropSelf(ModBlocks.SPINNING_MACHINE.get());
        add(ModBlocks.SILKWORM_REARING_TRAY.get(),
                net.minecraft.world.level.storage.loot.LootTable.lootTable().withPool(
                        net.minecraft.world.level.storage.loot.LootPool.lootPool()
                                .setRolls(net.minecraft.world.level.storage.loot.providers.number.ConstantValue.exactly(1))
                                .add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(ModBlocks.SILKWORM_REARING_TRAY.get())
                                        .apply(net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction
                                                .copyComponents(net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction.Source.BLOCK_ENTITY)
                                                .include(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA)))));
        dropSelf(ModBlocks.LOOM.get());
        dropSelf(ShoppingBags.BAGGER.get());
        dropSelf(ShoppingBags.RE_BAGGER.get());
        dropSelf(ModBlocks.SEWING_MACHINE.get());
        dropSelf(ModBlocks.WALL_HANGER.get());
        dropSelf(ModBlocks.CLIP_WALL_HANGER.get());
        add(ModBlocks.CLOTHING_RACK.get(), createDoorTable(ModBlocks.CLOTHING_RACK.get()));
        add(ModBlocks.CLIP_CLOTHING_RACK.get(), createDoorTable(ModBlocks.CLIP_CLOTHING_RACK.get()));
        add(ModBlocks.WARDROBE.get(), createDoorTable(ModBlocks.WARDROBE.get()));
    }

    private void addCropDrops(Block crop, Item produce, Item seeds) {
        var mature = LootItemBlockStatePropertyCondition.hasBlockStateProperties(crop)
                .setProperties(StatePropertiesPredicate.Builder.properties().hasProperty(CropBlock.AGE, CropBlock.MAX_AGE));
        var amount = seeds == ModItems.FLAX_SEEDS.get()
                ? SetItemCountFunction.setCount(BinomialDistributionGenerator.binomial(1, 0.25F), true)
                : SetItemCountFunction.setCount(UniformGenerator.between(1, seeds == ModItems.COTTON_SEEDS.get() ? 3 : 2));
        add(crop, applyExplosionDecay(crop, LootTable.lootTable()
                .withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                        .add(LootItem.lootTableItem(produce).when(mature).otherwise(LootItem.lootTableItem(seeds))))
                .withPool(LootPool.lootPool().setRolls(ConstantValue.exactly(1)).when(mature)
                        .add(LootItem.lootTableItem(seeds).apply(amount)))));
    }

    @Override
    protected Iterable<Block> getKnownBlocks() {
        return ModRegistries.BLOCKS.getEntries().stream().<Block>map(DeferredHolder::get).toList();
    }
}
