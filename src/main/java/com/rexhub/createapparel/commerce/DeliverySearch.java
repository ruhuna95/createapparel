package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.citizen.CitizenNavigation;
import com.rexhub.createapparel.citizen.population.CitizenIntent;
import com.rexhub.createapparel.citizen.route.CitizenPathfindingScheduler;
import com.rexhub.createapparel.citizen.route.CitizenRouteMovement;
import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.fashion.FashionWorldIndex;
import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.depot.DepotBehaviour;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class DeliverySearch {
    private static final int REST_TICKS = 20, RETRY_TICKS = 100;
    private final Delivery delivery;
    private final List<Blocked> blocked = new ArrayList<>();
    private record Blocked(Pickup pickup, int retryAtRemainingTicks) {}
    private Pickup candidate;
    private List<Vec3> approaches = List.of();
    private int nextApproach;
    private int delay, settled, stalled;
    private boolean moving;
    private double bestDistance;

    DeliverySearch(Delivery delivery) { this.delivery = delivery; }

    void reset(int stagger) {
        candidate = null;
        approaches = List.of();
        nextApproach = 0;
        moving = false;
        blocked.clear();
        delay = Math.floorMod(stagger, ModConfigs.SERVER.economy.searchInterval.get());
    }

    private record Pickup(BlockPos pos, Vec3 point, Object holder, ItemStack box) {
        boolean same(Pickup other) {
            return holder == other.holder && point.distanceToSqr(other.point) < 0.0001 && ItemStack.matches(box, other.box);
        }
        ItemStack take() {
            if (holder instanceof PackagerBlockEntity machine)
                return machine.inventory.extractItem(0, 1, false);
            if (holder instanceof DepotBlockEntity depot) {
                depot.getBehaviour(DepotBehaviour.TYPE).removeHeldItem();
                depot.notifyUpdate();
            } else if (holder instanceof PackageEntity entity) entity.discard();
            else return ItemStack.EMPTY;
            return box;
        }
    }

    private static ItemStack available(ServerLevel level, BlockPos pos, Object holder) {
        if (!Offer.loaded(level, pos)) return ItemStack.EMPTY;
        if (holder instanceof PackageEntity entity) {
            return entity.isAlive() && entity.onGround() && !entity.isPassenger()
                    && entity.getDeltaMovement().horizontalDistanceSqr() <= .0001 && entity.blockPosition().equals(pos)
                    ? entity.getBox() : ItemStack.EMPTY;
        }
        if (holder != level.getBlockEntity(pos)) return ItemStack.EMPTY;
        if (holder instanceof PackagerBlockEntity machine && machine.animationTicks == 0 && !machine.animationInward)
            return machine.heldBox;
        if (holder instanceof DepotBlockEntity depot) return depot.getHeldItem();
        return ItemStack.EMPTY;
    }

    private static Vec3 point(BlockPos pos, Object holder) {
        if (holder instanceof PackageEntity entity) return entity.position();
        var center = Vec3.atCenterOf(pos);
        return holder instanceof DepotBlockEntity ? center.add(0, .45, 0) : center;
    }

    private boolean inReach(Citizen citizen, Pickup pickup) {
        if (citizen.distanceToSqr(pickup.point) > 4) return false;
        var level = (ServerLevel) citizen.level();
        var from = citizen.blockPosition();
        if (!Offer.loaded(level, new BlockPos(from.getX(), 0, pickup.pos.getZ()))
                || !Offer.loaded(level, new BlockPos(pickup.pos.getX(), 0, from.getZ()))) return false;
        var hit = level.clip(new ClipContext(citizen.getEyePosition(), pickup.point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, citizen));
        return hit.getType() == HitResult.Type.MISS || !(pickup.holder instanceof PackageEntity) && hit.getBlockPos().equals(pickup.pos);
    }

    private void search(Citizen citizen, ServerLevel level, BlockPos center, int wait) {
        int radius = ModConfigs.SERVER.economy.searchRadius.get();
        int height = ModConfigs.SERVER.economy.searchHeight.get();
        blocked.removeIf(entry -> wait <= entry.retryAtRemainingTicks);
        var positions = FashionWorldIndex.get(level).outputs(Vec3.atCenterOf(center), radius + height);
        for (var pos : positions)
            if (inside(center, pos, radius, height) && Offer.loaded(level, pos))
                consider(citizen, level, pos, level.getBlockEntity(pos));
        for (var box : level.getEntitiesOfClass(PackageEntity.class, new AABB(center).inflate(radius, height, radius))) {
            var pos = box.blockPosition();
            if (inside(center, pos, radius, height)) consider(citizen, level, pos, box);
        }
        settled = 0;
    }

    private static boolean inside(BlockPos center, BlockPos pos, int radius, int height) {
        int x = pos.getX() - center.getX(), z = pos.getZ() - center.getZ();
        return Math.abs(pos.getY() - center.getY()) <= height && x * x + z * z <= radius * radius;
    }

    private void consider(Citizen citizen, ServerLevel level, BlockPos pos, @javax.annotation.Nullable Object holder) {
        if (holder == null) return;
        var box = available(level, pos, holder);
        if (!delivery.mine(box)) return;
        var pickup = new Pickup(pos, point(pos, holder), holder, box.copy());
        for (var entry : blocked) if (pickup.same(entry.pickup) && !inReach(citizen, pickup)) return;
        if (candidate != null) {
            boolean direct = inReach(citizen, pickup);
            if (direct != inReach(citizen, candidate)) {
                if (!direct) return;
            } else if (citizen.distanceToSqr(candidate.point) <= citizen.distanceToSqr(pickup.point)) return;
        }
        candidate = pickup;
    }

    private void stopMoving(Citizen citizen) {
        var intent = citizen.intents().active();
        if (moving && intent != null && intent.source() == CitizenIntent.Source.FASHION) citizen.intents().cancel();
        moving = false;
    }

    private void abandon(Citizen citizen) {
        stopMoving(citizen);
        candidate = null;
        approaches = List.of();
        nextApproach = 0;
    }

    private static List<Vec3> approaches(Citizen citizen, CitizenShopping shopping, Pickup pickup) {
        var points = new ArrayList<Vec3>(4);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var adjacent = pickup.pos.relative(side);
            for (int dy = -1; dy <= 1; dy++) {
                var feet = adjacent.offset(0, dy, 0);
                var point = Vec3.atBottomCenterOf(feet);
                if (point.distanceToSqr(pickup.point) <= 4
                        && shopping.canApproach(feet, pickup.pos, pickup.point, !(pickup.holder instanceof PackageEntity)))
                    points.add(point);
            }
        }
        points.sort(Comparator.comparingDouble(citizen::distanceToSqr));
        return points;
    }

    private boolean failed(Citizen citizen, ServerLevel level) {
        var intent = citizen.intents().active();
        if (intent == null || intent.source() != CitizenIntent.Source.FASHION || intent.position() == null) return true;
        if (CitizenPathfindingScheduler.get(level).pending(citizen)
                || citizen.routeMovement().state() == CitizenRouteMovement.State.WAIT_CROSSING
                || ((CitizenNavigation) citizen.getNavigation()).transportProgress()) return false;
        if (intent.retryCount() > 0 || citizen.routeMovement().consecutiveFailures() > 0) return true;
        double distance = citizen.position().distanceTo(intent.position());
        if (distance < bestDistance - .25) {
            bestDistance = distance;
            stalled = 0;
        }
        return ++stalled >= RETRY_TICKS;
    }

    ItemStack tick(Citizen citizen, CitizenShopping shopping, BlockPos center, int wait) {
        var level = (ServerLevel) citizen.level();
        if (delay > 0) delay--;
        if (candidate == null) {
            if (delay == 0) {
                delay = ModConfigs.SERVER.economy.searchInterval.get();
                search(citizen, level, center, wait);
            }
            return ItemStack.EMPTY;
        }
        var current = candidate;
        if (!ItemStack.matches(current.box, available(level, current.pos, current.holder))
                || current.point.distanceToSqr(point(current.pos, current.holder)) >= .0001) {
            abandon(citizen);
            return ItemStack.EMPTY;
        }
        if (++settled < REST_TICKS) return ItemStack.EMPTY;
        if (inReach(citizen, current)) {
            abandon(citizen);
            return current.take();
        }
        if (settled == REST_TICKS) approaches = approaches(citizen, shopping, current);
        if (moving) {
            if (!failed(citizen, level)) return ItemStack.EMPTY;
            stopMoving(citizen);
        }
        if (citizen.intents().active() != null) return ItemStack.EMPTY;
        // Exhaust this snapshot before retrying any failed point, even on slow routes.
        while (nextApproach < approaches.size()) {
            var target = approaches.get(nextApproach++);
            if (settled > REST_TICKS && !shopping.canApproach(BlockPos.containing(target), current.pos,
                    current.point, !(current.holder instanceof PackageEntity))) continue;
            moving = shopping.moveTo(target);
            bestDistance = citizen.position().distanceTo(target);
            stalled = 0;
            return ItemStack.EMPTY;
        }
        blocked.add(new Blocked(candidate, wait - RETRY_TICKS));
        abandon(citizen);
        return ItemStack.EMPTY;
    }
}
