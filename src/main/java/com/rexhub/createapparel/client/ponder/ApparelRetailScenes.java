package com.rexhub.createapparel.client.ponder;

import com.rexhub.createapparel.advertisement.AdvertisementPanelBlockEntity;
import com.rexhub.createapparel.advertisement.AdvertisementRegistries;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.rexhub.createapparel.guide.RetailGuide;
import com.rexhub.createapparel.init.ModEntities;
import com.rexhub.createapparel.init.ModItems;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.simibubi.create.content.logistics.box.PackageStyles;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import com.simibubi.create.infrastructure.ponder.scenes.highLogistics.PonderHilo;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

public final class ApparelRetailScenes {
    private ApparelRetailScenes() { }

    public static void build(SceneBuilder builder, SceneBuildingUtil util) {
        var scene = new CreateSceneBuilder(builder);
        scene.title(RetailGuide.ID, RetailGuide.title(false));
        scene.configureBasePlate(1, 1, 5);
        scene.scaleSceneView(1.05F);
        scene.showBasePlate();
        BlockPos register = util.grid().at(3, 2, 3), seat = register.north(), storage = util.grid().at(1, 1, 3);
        scene.world().setBlock(register.below(), Blocks.SMOOTH_STONE.defaultBlockState(), false);
        scene.world().setBlock(register, AllBlocks.STOCK_TICKER.getDefaultState(), false);
        scene.world().setBlock(storage, Blocks.CHEST.defaultBlockState(), false);
        scene.world().showSection(util.select().position(register.below()), Direction.DOWN);
        scene.world().showSection(util.select().position(register), Direction.DOWN);
        scene.world().showSection(util.select().position(storage), Direction.DOWN);
        var packager = storage.south();
        scene.world().setBlock(packager, AllBlocks.PACKAGER.getDefaultState().setValue(PackagerBlock.FACING, Direction.SOUTH), false);
        scene.world().showSection(util.select().position(packager), Direction.NORTH);
        scene.idle(15);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.BLUE, storage, new AABB(storage).expandTowards(0, 0, 1), 60);
        text(scene, util, 0, register);

        scene.world().setBlock(seat.below(), Blocks.SMOOTH_STONE.defaultBlockState(), false);
        scene.world().setBlock(seat, AllBlocks.SEATS.get(DyeColor.WHITE).getDefaultState(), false);
        scene.world().showSection(util.select().fromTo(seat.below(), seat), Direction.DOWN);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.GREEN, seat, new AABB(seat), 60);
        text(scene, util, 1, seat);
        scene.world().setBlock(seat, Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(seat.below(), AllBlocks.SEATS.get(DyeColor.WHITE).getDefaultState(), false);
        SeatEntity[] cashierSeat = new SeatEntity[1];
        scene.world().createEntity(level -> {
            var entity = new SeatEntity(com.simibubi.create.AllEntityTypes.SEAT.get(), level);
            entity.setPos(Vec3.atBottomCenterOf(seat.below()));
            cashierSeat[0] = entity;
            return entity;
        });
        scene.world().createEntity(level -> {
            var cashier = Objects.requireNonNull(EntityType.VILLAGER.create(level));
            cashier.setNoAi(true);
            cashier.setNoGravity(true);
            cashier.setPos(Vec3.atBottomCenterOf(seat.below()));
            var vehicle = Objects.requireNonNull(cashierSeat[0]);
            cashier.startRiding(vehicle, true);
            vehicle.positionRider(cashier);
            cashier.setOldPosAndRot();
            return cashier;
        });
        scene.effects().indicateSuccess(register);
        text(scene, util, 2, seat.below());

        var rack = new ItemStack(ModItems.CLOTHING_RACK.get());
        scene.overlay().showControls(util.vector().topOf(register), Pointing.DOWN, 50).rightClick().withItem(rack);
        scene.idle(25);
        scene.effects().indicateSuccess(register);
        text(scene, util, 3, register);
        BlockPos display = util.grid().at(5, 1, 3), advertisement = util.grid().at(4, 2, 5);
        scene.world().createEntity(level -> {
            var mannequin = Objects.requireNonNull(ModEntities.FULL_MANNEQUIN_WHITE_CLASSIC.get().create(level));
            mannequin.setPos(Vec3.atBottomCenterOf(display));
            mannequin.mannequinState().loadout().setStackInSlot(com.rexhub.createapparel.garment.GarmentSlot.TOP.ordinal(), shirt());
            return mannequin;
        });
        scene.world().setBlock(advertisement, AdvertisementRegistries.BILLBOARD_PANEL.get().defaultBlockState(), false);
        scene.world().showSection(util.select().position(advertisement), Direction.DOWN);
        scene.overlay().showControls(util.vector().topOf(display), Pointing.DOWN, 45).rightClick();
        scene.idle(50);
        scene.overlay().showControls(util.vector().topOf(seat), Pointing.DOWN, 60).rightClick()
                .withItem(com.simibubi.create.AllItems.SHOPPING_LIST.asStack());
        text(scene, util, 4, seat);
        var pickup = register.south();
        scene.world().setBlock(pickup, AllBlocks.DEPOT.getDefaultState(), false);
        scene.world().showSection(util.select().position(pickup), Direction.DOWN);
        var goods = new net.neoforged.neoforge.items.ItemStackHandler(9);
        goods.setStackInSlot(0, shirt());
        scene.world().createItemOnBeltLike(pickup, Direction.NORTH,
                com.simibubi.create.content.logistics.box.PackageItem.containing(goods));
        scene.effects().indicateSuccess(pickup);
        text(scene, util, 5, pickup);
        scene.markAsFinished();
    }

    private static void text(CreateSceneBuilder scene, SceneBuildingUtil util, int index, BlockPos target) {
        scene.overlay().showText(90).attachKeyFrame().text(RetailGuide.text(index, false)).pointAt(util.vector().topOf(target)).placeNearTarget();
        scene.idle(100);
    }

    private static ItemStack shirt() {
        var stack = new ItemStack(ModItems.T_SHIRT.get());
        new com.rexhub.createapparel.garment.GarmentData(com.rexhub.createapparel.material.FabricMaterial.COTTON, "plain",
                com.rexhub.createapparel.material.FabricColor.BLUE, java.util.Optional.empty(), java.util.Optional.empty()).write(stack);
        return stack;
    }

    public static void packing(SceneBuilder builder, SceneBuildingUtil util) {
        var scene = new CreateSceneBuilder(builder);
        scene.title("shopping_bags", "Packing orders in shopping bags");
        var machine = setup(scene, util, false);
        var steps = RetailGuide.PACKING;
        explain(scene, util, steps[0][0], machine.south());
        power(scene, util, machine);
        PonderHilo.packagerCreate(scene, machine, bag(0, DyeColor.LIGHT_BLUE));
        scene.idle(25);
        explain(scene, util, steps[1][0], machine);
        configure(scene, util, machine, steps[2][0]);
        PonderHilo.packagerClear(scene, machine);
        scene.idle(15);
        power(scene, util, machine);
        var red = bag(1, DyeColor.RED);
        PonderHilo.packagerCreate(scene, machine, red);
        scene.idle(25);
        explain(scene, util, steps[3][0], machine);
        var depot = machine.north();
        dispatch(scene, util, machine, red);
        var receiver = depot.west();
        scene.world().setBlock(receiver.west(), Blocks.CHEST.defaultBlockState(), false);
        scene.world().setBlock(receiver, AllBlocks.PACKAGER.getDefaultState().setValue(PackagerBlock.FACING, Direction.EAST), false);
        scene.world().showSection(util.select().fromTo(receiver.west(), receiver), Direction.DOWN);
        scene.idle(25);
        scene.world().removeItemsFromBelt(depot);
        PonderHilo.packagerUnpack(scene, receiver, red);
        scene.idle(25);
        scene.overlay().showControls(util.vector().topOf(receiver.west()), Pointing.DOWN, 45).withItem(shirt());
        explain(scene, util, steps[4][0], receiver);
        scene.markAsFinished();
    }

    public static void repacking(SceneBuilder builder, SceneBuildingUtil util) {
        var scene = new CreateSceneBuilder(builder);
        scene.title("repacking_bags", "Combining split orders with a Re-Bagger");
        var machine = setup(scene, util, true);
        var steps = RetailGuide.REPACKING;
        var stock = machine.south();
        var parcel = PackageStyles.getDefaultBox().copy();
        scene.overlay().showControls(util.vector().topOf(stock), Pointing.DOWN, 40).withItem(parcel);
        explain(scene, util, steps[0][0], stock);
        scene.world().toggleRedstonePower(util.select().fromTo(machine, machine.above()));
        scene.effects().indicateRedstone(machine.above());
        scene.idle(10);
        explain(scene, util, steps[1][0], machine);
        configure(scene, util, machine, steps[2][0]);
        scene.overlay().showControls(util.vector().topOf(stock), Pointing.DOWN, 35).withItem(bag(0, DyeColor.PINK));
        scene.idle(35);
        scene.effects().indicateSuccess(stock);
        var combined = bag(3, DyeColor.YELLOW);
        PonderHilo.packagerCreate(scene, machine, combined);
        scene.idle(25);
        dispatch(scene, util, machine, combined);
        explain(scene, util, steps[3][0], machine.north());
        scene.world().removeItemsFromBelt(machine.north());
        scene.overlay().showControls(util.vector().topOf(stock), Pointing.DOWN, 30).withItem(parcel);
        scene.idle(30);
        PonderHilo.packagerCreate(scene, machine, parcel);
        scene.idle(25);
        PonderHilo.packagerClear(scene, machine);
        scene.world().createItemOnBeltLike(machine.north(), Direction.SOUTH, parcel);
        explain(scene, util, steps[4][0], machine.north());
        scene.markAsFinished();
    }

    private static BlockPos setup(CreateSceneBuilder scene, SceneBuildingUtil util, boolean repacking) {
        scene.configureBasePlate(1, 1, 5);
        scene.scaleSceneView(1.24F);
        scene.showBasePlate();
        scene.idle(5);
        var machine = util.grid().at(3, 1, 3);
        scene.world().setBlock(machine.south(), Blocks.CHEST.defaultBlockState(), false);
        scene.world().showSection(util.select().position(machine.south()), Direction.DOWN);
        scene.idle(12);
        var block = repacking ? ShoppingBags.RE_BAGGER.get() : ShoppingBags.BAGGER.get();
        scene.world().setBlock(machine, block.defaultBlockState().setValue(PackagerBlock.FACING, Direction.NORTH), false);
        scene.world().showSection(util.select().position(machine), Direction.SOUTH);
        scene.idle(16);
        scene.world().setBlock(machine.above(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR), false);
        scene.world().showSection(util.select().position(machine.above()), Direction.DOWN);
        scene.idle(12);
        return machine;
    }

    private static void power(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos machine) {
        var selection = util.select().fromTo(machine, machine.above());
        scene.world().toggleRedstonePower(selection);
        scene.effects().indicateRedstone(machine.above());
        scene.idle(10);
        scene.world().toggleRedstonePower(selection);
    }

    private static void configure(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos machine, String message) {
        scene.overlay().showControls(util.vector().blockSurface(machine, Direction.WEST), Pointing.RIGHT, 65)
                .rightClick().withItem(new ItemStack(ModItems.SMART_PHONE.get()));
        explain(scene, util, message, machine);
    }

    private static ItemStack bag(int size, DyeColor color) {
        return ShoppingBags.ITEMS.get(size * 16 + color.getId()).get().getDefaultInstance();
    }

    private static void dispatch(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos machine, ItemStack item) {
        var depot = machine.north();
        scene.world().setBlock(depot, AllBlocks.DEPOT.getDefaultState(), false);
        scene.world().showSection(util.select().position(depot), Direction.DOWN);
        scene.idle(15);
        PonderHilo.packagerClear(scene, machine);
        scene.world().createItemOnBeltLike(depot, Direction.SOUTH, item);
        scene.effects().indicateSuccess(depot);
        scene.idle(15);
    }

    private static void explain(CreateSceneBuilder scene, SceneBuildingUtil util, String message, BlockPos target) {
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.BLUE, target, new AABB(target), 45);
        scene.overlay().showText(80).attachKeyFrame().text(message).pointAt(util.vector().centerOf(target)).placeNearTarget();
        scene.idle(90);
    }
}
