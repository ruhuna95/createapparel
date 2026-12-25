package com.rexhub.createapparel.client.ponder;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.rexhub.createapparel.guide.ProductionGuide;
import com.rexhub.createapparel.init.ModItems;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public final class ApparelPonderPlugin implements PonderPlugin {
    public static final ResourceLocation PRODUCTION = ResourceLocation.fromNamespaceAndPath(CreateApparel.MOD_ID, "production");
    public static final ResourceLocation RETAIL = ResourceLocation.fromNamespaceAndPath(CreateApparel.MOD_ID, "retail");

    @Override
    public String getModId() { return CreateApparel.MOD_ID; }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        var displays = new java.util.ArrayList<ResourceLocation>();
        displays.add(ModItems.CLOTHING_RACK.getId());
        displays.add(ModItems.CLIP_CLOTHING_RACK.getId());
        ModItems.mannequins().values().forEach(item -> displays.add(item.getId()));
        helper.forComponents(List.of(ShoppingBags.BAGGER.getId()))
                .addStoryBoard("production", ApparelRetailScenes::packing, RETAIL);
        helper.forComponents(List.of(ShoppingBags.RE_BAGGER.getId()))
                .addStoryBoard("production", ApparelRetailScenes::repacking, RETAIL);
        helper.forComponents(displays)
                .addStoryBoard("production", ApparelRetailScenes::build, RETAIL);
        register(helper, List.of(ModItems.SPINNING_MACHINE.getId()), ProductionGuide.SPINNING, ProductionGuide.SPINNING_AUTOMATION);
        register(helper, List.of(ModItems.LOOM.getId()), ProductionGuide.WEAVING, ProductionGuide.WEAVING_AUTOMATION);
        register(helper, List.of(ModItems.SEWING_MACHINE.getId()),
                ProductionGuide.PATTERN, ProductionGuide.SEWING, ProductionGuide.SEWING_AUTOMATION);
        register(helper, List.of(ModItems.SILKWORM_REARING_TRAY.getId()),
                ProductionGuide.REARING, ProductionGuide.REARING_AUTOMATION);
    }

    private static void register(PonderSceneRegistrationHelper<ResourceLocation> helper,
                                 List<ResourceLocation> items, ProductionGuide... guides) {
        for (var guide : guides) {
            helper.forComponents(items).addStoryBoard("production", (builder, util) ->
                    ApparelProductionScenes.build(guide, builder, util), PRODUCTION);
        }
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        helper.registerTag(RETAIL).title("Apparel Shops").description("Stock Keepers and shopping lists")
                .item(ModItems.CLOTHING_RACK.get()).addToIndex().register();
        helper.addToTag(RETAIL).add(ModItems.CLOTHING_RACK.getId());
        helper.addToTag(RETAIL).add(ShoppingBags.BAGGER.getId());
        helper.addToTag(RETAIL).add(ShoppingBags.RE_BAGGER.getId());
        helper.registerTag(PRODUCTION).title("Apparel Production")
                .description("Spinning, weaving, sewing and silkworm rearing")
                .item(ModItems.SEWING_MACHINE.get()).addToIndex().register();
        for (var item : List.of(ModItems.SPINNING_MACHINE, ModItems.LOOM, ModItems.SEWING_MACHINE, ModItems.SILKWORM_REARING_TRAY)) {
            helper.addToTag(PRODUCTION).add(item.getId());
        }
    }
}
