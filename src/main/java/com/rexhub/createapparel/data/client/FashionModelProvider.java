package com.rexhub.createapparel.data.client;

import com.rexhub.createapparel.advertisement.AdvertisementRegistries;
import com.rexhub.createapparel.commerce.BagSettings;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import com.rexhub.createapparel.advertisement.AdvertisementPanelBlock;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ConfiguredModel;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

public final class FashionModelProvider extends BlockStateProvider {
    public FashionModelProvider(PackOutput output, ExistingFileHelper helper) {
        super(output, "createapparel", helper);
        for (String name : java.util.List.of("billboard_panel", "signage_panel"))
            helper.trackGenerated(modLoc("item/" + name), net.minecraft.server.packs.PackType.CLIENT_RESOURCES, ".png", "textures");
    }
    @Override public String getName() { return "Create: Apparel fashion retail and advertisement models"; }
    @Override protected void registerStatesAndModels() {
        bagger(false);
        bagger(true);
        for (int i = 0; i < ShoppingBags.ITEMS.size(); i++) {
            int size = i >= 64 ? 1 : i / 16;
            var id = ShoppingBags.ITEMS.get(i).getId();
            var bag = itemModels().withExistingParent(id.getPath(), modLoc("item/shopping_bag/" + ShoppingBags.SIZES[size]));
            if (i >= 64) {
                String logo = BagSettings.LOGOS.get(i - 64);
                bag.texture("print", "create:item/package/rare_" + logo)
                        .texture("paper", modLoc("item/shopping_bag/" + (logo.equals("creeper") ? "sage" : "kraft")));
            } else {
                bag.texture("paper", modLoc("item/shopping_bag/" + net.minecraft.world.item.DyeColor.byId(i % 16).getName()));
            }
        }
        for (var block : java.util.List.of(AdvertisementRegistries.BILLBOARD_PANEL.get(), AdvertisementRegistries.SIGNAGE_PANEL.get())) {
            String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath();
            var model = models().getBuilder(name).texture("frame", block == AdvertisementRegistries.SIGNAGE_PANEL.get() ? "minecraft:block/black_concrete" : "minecraft:block/iron_block").texture("particle", "#frame");
            model.element().from(0, 0, 14).to(16, 16, 16).allFaces((direction, face) -> face.texture("#frame")).end();
            getVariantBuilder(block).forAllStatesExcept(state -> ConfiguredModel.builder().modelFile(model)
                    .rotationY((int) (state.getValue(AdvertisementPanelBlock.FACING).toYRot() + 180) % 360).build(), AdvertisementPanelBlock.PART);
            itemModels().withExistingParent(name, mcLoc("item/generated")).texture("layer0", modLoc("item/" + name));
        }
    }

    private void bagger(boolean repackage) {
        var machine = repackage ? ShoppingBags.RE_BAGGER : ShoppingBags.BAGGER;
        String name = machine.getId().getPath();
        String parent = repackage ? "repackager" : "packager";
        var frame = modLoc("block/bagger/" + (repackage ? "re_frame" : "frame"));
        getVariantBuilder(machine.get()).forAllStates(state -> {
            var facing = state.getValue(PackagerBlock.FACING);
            boolean linked = !repackage && state.getValue(PackagerBlock.LINKED);
            boolean vertical = facing.getAxis().isVertical();
            boolean powered = state.getValue(PackagerBlock.POWERED);
            String suffix = (vertical ? "_vertical" : "") + (linked ? "_linked" : powered ? "_powered" : "");
            String indicator = linked ? "linked" : powered ? "powered" : "idle";
            var model = models().getBuilder(name + suffix)
                    .parent(new ModelFile.UncheckedModelFile("create:block/" + parent + "/block" + suffix))
                    .renderType("minecraft:cutout_mipped")
                    .texture("0", frame)
                    .texture(vertical ? "5" : "2", modLoc("block/bagger/" + indicator));
            return ConfiguredModel.builder().modelFile(model).rotationY(facing.getAxis().isVertical() ? 0 : (int) facing.toYRot()).build();
        });
        itemModels().getBuilder(name)
                .parent(new ModelFile.UncheckedModelFile("create:block/" + parent + "/item"))
                .texture("0", frame)
                .texture("2", modLoc("block/bagger/idle"));
    }
}
