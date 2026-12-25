package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.fashion.FashionEvaluator;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.garment.GarmentItem;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.depot.DepotBehaviour;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.stockTicker.PackageOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.items.ItemStackHandler;
import java.util.*;

final class Delivery {
    private CompoundTag receipt = new CompoundTag();
    private List<BigItemStack> remaining = List.of();
    private final ItemStackHandler inventory = new ItemStackHandler(9);
    private ItemStack previous = ItemStack.EMPTY;
    private int wait, eating, delay, settled;
    private boolean success;
    private String failure = "";
    private Pickup candidate;

    void begin(Citizen buyer, Offer offer, UUID transaction, int order, Currency currency, long amount) {
        receipt = offer.source().save();
        currency.save(receipt);
        receipt.putUUID("Buyer", buyer.getUUID());
        receipt.putUUID(CitizenCheckout.TRANSACTION, transaction);
        receipt.putInt("Order", order);
        receipt.putLong("Ticker", offer.ticker().asLong());
        receipt.putLong("Paid", amount);
        receipt.put("Goods", new PackageOrder(offer.goods()).write());
        remaining = PackageOrder.read(receipt.getCompound("Goods")).stacks();
        wait = ModConfigs.SERVER.economy.waitTicks.get();
        delay = Math.floorMod(buyer.getId(), ModConfigs.SERVER.economy.searchInterval.get());
        eating = settled = 0;
        candidate = null;
        failure = "";
        success = false;
    }

    void confirm() { receipt.putBoolean("Confirmed", true); }
    boolean success() { return success; }
    String failure() { return failure; }
    String status() {
        return "order=" + receipt.getInt("Order") + " confirmed=" + receipt.getBoolean("Confirmed") + " wait=" + wait + " eating=" + eating;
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

    private boolean mine(ItemStack box) {
        if (box.isEmpty() || box.getCount() != 1 || !PackageItem.isPackage(box) || PackageItem.getOrderId(box) != receipt.getInt("Order")) return false;
        var tag = box.getTag();
        return tag != null && tag.hasUUID(CitizenCheckout.TRANSACTION)
                && receipt.getUUID(CitizenCheckout.TRANSACTION).equals(tag.getUUID(CitizenCheckout.TRANSACTION))
                && CitizenCheckout.subtract(remaining, CitizenCheckout.contents(box, remaining)) != null;
    }

    @javax.annotation.Nullable
    private Pickup locate(ServerLevel level, BlockPos pos, Object holder) {
        if (!Offer.loaded(level, pos)) return null;
        if (holder instanceof PackageEntity entity) {
            if (!entity.isAlive() || !entity.onGround() || entity.isPassenger() || entity.getDeltaMovement().horizontalDistanceSqr() > .0001
                    || !entity.blockPosition().equals(pos) || !mine(entity.getBox())) return null;
            return new Pickup(pos, entity.position(), entity, entity.getBox().copy());
        }
        var block = level.getBlockEntity(pos);
        if (block instanceof PackagerBlockEntity machine && machine.animationTicks == 0 && !machine.animationInward
                && mine(machine.heldBox)) return new Pickup(pos, Vec3.atCenterOf(pos), machine, machine.heldBox.copy());
        if (block instanceof DepotBlockEntity depot && mine(depot.getHeldItem()))
            return new Pickup(pos, Vec3.atCenterOf(pos).add(0, .45, 0), depot, depot.getHeldItem().copy());
        return null;
    }

    @javax.annotation.Nullable
    private Pickup search(ServerLevel level, BlockPos center) {
        int radius = ModConfigs.SERVER.economy.searchRadius.get();
        int height = ModConfigs.SERVER.economy.searchHeight.get();
        var point = Vec3.atCenterOf(center);
        var positions = com.rexhub.createapparel.fashion.FashionWorldIndex.get(level).outputs(point, radius + height);
        for (var pos : positions) {
            if (Math.abs(pos.getY() - center.getY()) > height || horizontalSquared(center, pos) > radius * radius) continue;
            var result = locate(level, pos, null);
            if (result != null) return result;
        }
        for (var box : level.getEntitiesOfClass(PackageEntity.class, new AABB(center).inflate(radius, height, radius))) {
            var pos = box.blockPosition();
            if (Math.abs(pos.getY() - center.getY()) > height || horizontalSquared(center, pos) > radius * radius) continue;
            var result = locate(level, pos, box);
            if (result != null) return result;
        }
        return null;
    }

    private static int horizontalSquared(BlockPos center, BlockPos pos) {
        int x = pos.getX() - center.getX(), z = pos.getZ() - center.getZ();
        return x * x + z * z;
    }

    boolean tick(Citizen citizen, CitizenShopping shopping) {
        var level = (ServerLevel) citizen.level();
        if (!receipt.hasUUID("Buyer") || !receipt.getUUID("Buyer").equals(citizen.getUUID()) ||
                !receipt.hasUUID(CitizenCheckout.TRANSACTION)) { failure = "invalid receipt"; return true; }
        if (!level.dimension().location().toString().equals(receipt.getString("Dimension"))) return false;
        if (eating > 0) return eat(citizen, level);
        var center = BlockPos.of(receipt.getLong("Ticker"));
        if (!Offer.loaded(level, center)) return false;
        if (--wait < 0) {
            failure = receipt.getBoolean("Confirmed") ? "delivery timeout" : "dispatch uncertain";
            clear();
            return true;
        }
        if (candidate == null) {
            if (--delay > 0) return false;
            delay = ModConfigs.SERVER.economy.searchInterval.get();
            candidate = search(level, center);
            settled = 0;
            return false;
        }
        var current = locate(level, candidate.pos, candidate.holder);
        if (current == null || !candidate.same(current)) {
            candidate = null;
            if (citizen.intents().active() != null && citizen.intents().active().source() ==
                    com.rexhub.createapparel.citizen.population.CitizenIntent.Source.FASHION) citizen.intents().cancel();
            return false;
        }
        if (++settled < 20) return false;
        if (citizen.distanceToSqr(current.point) > 4) {
            if (citizen.intents().active() == null && settled % 20 == 0) shopping.move(Vec3.atBottomCenterOf(current.pos));
            return false;
        }
        var hit = level.clip(new ClipContext(citizen.getEyePosition(), current.point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, citizen));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(current.pos)) return false;
        var actual = current.take();
        candidate = null;
        if (!mine(actual)) return false;
        citizen.swing(InteractionHand.MAIN_HAND);
        var contents = CitizenCheckout.contents(actual, remaining);
        remaining = Objects.requireNonNull(CitizenCheckout.subtract(remaining, contents));
        for (var entry : contents) {
            var stack = entry.stack.copyWithCount(entry.count);
            if (stack.getItem() instanceof GarmentItem) {
                var state = citizen.citizenState();
                var definition = state.loadout().definition(stack).orElse(null);
                if (definition != null && FashionEvaluator.eligible(citizen, stack, definition.defaultSlot())) {
                    var slot = definition.defaultSlot();
                    state.loadout().setStackInSlot(slot.ordinal(), stack.copyWithCount(1));
                    state.fashion().purchased(slot, Objects.requireNonNull(PurchasedRegisterRef.load(receipt)));
                    citizen.syncState();
                }
            } else if (stack.isEdible() || stack.getUseAnimation() == UseAnim.DRINK || stack.getUseAnimation() == UseAnim.EAT) {
                for (int i = 0; i < inventory.getSlots() && !stack.isEmpty(); i++) stack = inventory.insertItem(i, stack, false);
            }
        }
        if (!remaining.isEmpty()) return false;
        if (!receipt.getBoolean("Confirmed")) {
            Sales.record(level, center, receipt.getLong("Paid"));
            confirm();
        }
        if (!inventory.getStackInSlot(0).isEmpty()) {
            previous = citizen.getMainHandItem().copy();
            citizen.setItemInHand(InteractionHand.MAIN_HAND, inventory.extractItem(0, 1, false));
            eating = 40;
            return false;
        }
        success = true;
        return true;
    }

    private boolean eat(Citizen citizen, ServerLevel level) {
        citizen.getNavigation().stop();
        var food = citizen.getMainHandItem();
        if (eating % 5 == 0 && !food.isEmpty()) {
            boolean drink = food.getUseAnimation() == UseAnim.DRINK;
            level.playSound(null, citizen.blockPosition(), drink ? SoundEvents.GENERIC_DRINK : SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, .45f, 1);
            var point = citizen.getEyePosition().add(citizen.getLookAngle().scale(.25));
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food), point.x, point.y - .15, point.z, 5, .08, .05, .08, .02);
            citizen.swing(InteractionHand.MAIN_HAND);
        }
        if (--eating > 0) return false;
        citizen.setItemInHand(InteractionHand.MAIN_HAND, previous);
        previous = ItemStack.EMPTY;
        clear();
        success = true;
        return true;
    }

    void dying(Citizen citizen) {
        if (eating > 0) citizen.setItemInHand(InteractionHand.MAIN_HAND, previous);
        clear();
    }

    private void clear() {
        for (int i = 0; i < inventory.getSlots(); i++) inventory.setStackInSlot(i, ItemStack.EMPTY);
        candidate = null;
    }

    CompoundTag save() {
        var tag = receipt.copy();
        tag.put("Remaining", new PackageOrder(remaining).write());
        tag.put("Inventory", inventory.serializeNBT());
        tag.put("Previous", previous.save(new CompoundTag()));
        tag.putInt("Wait", wait);
        tag.putInt("Eating", eating);
        return tag;
    }

    void load(CompoundTag tag) {
        receipt = tag.copy();
        remaining = PackageOrder.read(tag.getCompound("Remaining")).stacks();
        var storage = tag.getCompound("Inventory").copy();
        storage.putInt("Size", 9);
        inventory.deserializeNBT(storage);
        previous = ItemStack.of(tag.getCompound("Previous"));
        wait = tag.getInt("Wait");
        eating = tag.getInt("Eating");
        candidate = null;
    }
}
