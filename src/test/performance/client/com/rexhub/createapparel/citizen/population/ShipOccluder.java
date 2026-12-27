package com.rexhub.createapparel.citizen.population;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;

final class ShipOccluder {
    private static String slug;

    static void create(ServerLevel level) {
        try {
            var player = level.getServer().getPlayerList().getPlayers().get(0);
            var origin = new BlockPos(15, -54, 14);
            level.setBlock(origin, Blocks.STONE.defaultBlockState(), 3);
            var creator = BuiltInRegistries.ITEM.entrySet().stream().filter(entry ->
                    entry.getKey().location().getNamespace().equals("valkyrienskies")
                    && entry.getKey().location().getPath().contains("ship_creator")).findFirst().orElseThrow().getValue();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(creator));
            creator.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(origin), Direction.UP, origin, false)));
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var api = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt");
            var world = api.getMethod("getShipObjectWorld", ServerLevel.class).invoke(null, level);
            var ship = ((Iterable<?>) call(world, "getAllShips")).iterator().next();
            slug = "mirror-qa-" + call(ship, "getId");
            call(ship, "setSlug", slug);
            call(ship, "setStatic", true);
            var center = (Vector3dc) call(call(ship, "getTransform"), "getPositionInShip");
            var start = BlockPos.containing(center.x(), center.y(), center.z());
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++)
                level.setBlock(start.offset(x,y,0), Blocks.STONE.defaultBlockState(), 3);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void move(ServerLevel level) {
        var server = level.getServer();
        int x = Scene.tick % 80 == 0 ? 0 : 10;
        if (server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                "vs teleport " + slug + " " + x + " -58 5 (0 0 0) (0 0 0) (0 0 0)") <= 0)
            throw new AssertionError("Ship teleport");
    }

    private static Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
        for (var method : target.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                method.trySetAccessible();
                return method.invoke(target, args);
            }
        }
        throw new NoSuchMethodException(name);
    }
}
