package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.fashion.FashionEvaluator;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.garment.GarmentItem;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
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
import net.neoforged.neoforge.items.ItemStackHandler;
import java.util.*;

final class Delivery {
    private CompoundTag receipt = new CompoundTag();
    private List<BigItemStack> remaining = List.of();
    private final ItemStackHandler inventory = new ItemStackHandler(9);
    private ItemStack pending = ItemStack.EMPTY, meal = ItemStack.EMPTY;
    private int wait, unloadedWait, eating, opening;
    private boolean lockedAtPickup;
    private boolean success;
    private String failure = "";
    private final DeliverySearch search = new DeliverySearch(this);

    void begin(Citizen buyer, Offer offer, UUID transaction, int order, Currency currency, long amount) {
        clear(buyer.getId());
        receipt = offer.source().save();
        currency.save(receipt);
        receipt.putUUID("Buyer", buyer.getUUID());
        receipt.putUUID(CitizenCheckout.TRANSACTION, transaction);
        receipt.putInt("Order", order);
        receipt.putLong("Ticker", offer.ticker().asLong());
        receipt.putLong("Paid", amount);
        receipt.put("Goods", OrderData.save(buyer.registryAccess(), offer.goods()));
        remaining = OrderData.read(buyer.registryAccess(), receipt.getCompound("Goods")).stacks();
        wait = ModConfigs.SERVER.economy.waitTicks.get();
        unloadedWait = ModConfigs.SERVER.economy.unloadedWaitTicks.get();
        failure = "";
        success = false;
    }

    void confirm() { receipt.putBoolean("Confirmed", true); }
    boolean success() { return success; }
    String failure() { return failure; }
    String status() {
        return "order=" + receipt.getInt("Order") + " confirmed=" + receipt.getBoolean("Confirmed")
                + " wait=" + wait + " unloadedWait=" + unloadedWait + " eating=" + eating;
    }

    boolean mine(ItemStack box) {
        if (box.isEmpty() || box.getCount() != 1 || !PackageItem.isPackage(box) || PackageItem.getOrderId(box) != receipt.getInt("Order")) return false;
        var tag = com.rexhub.createapparel.item.ItemData.read(box);
        return tag != null && tag.hasUUID(CitizenCheckout.TRANSACTION)
                && receipt.getUUID(CitizenCheckout.TRANSACTION).equals(tag.getUUID(CitizenCheckout.TRANSACTION))
                && CitizenCheckout.subtract(remaining, CitizenCheckout.contents(box, remaining)) != null;
    }

    boolean tick(Citizen citizen, CitizenShopping shopping) {
        var level = (ServerLevel) citizen.level();
        if (!receipt.hasUUID("Buyer") || !receipt.getUUID("Buyer").equals(citizen.getUUID()) ||
                !receipt.hasUUID(CitizenCheckout.TRANSACTION)) return fail("invalid receipt");
        if (eating > 0) return eat(citizen, level);
        if (opening > 0) {
            citizen.getNavigation().stop();
            if (citizen.shoppingVisual().item().isEmpty()) showPackage(citizen);
            if (--opening > 0) return false;
            citizen.showShoppingVisual(ShoppingVisual.NONE);
            var box = pending;
            pending = ItemStack.EMPTY;
            return open(citizen, box);
        }
        var center = level.dimension().location().toString().equals(receipt.getString("Dimension"))
                ? BlockPos.of(receipt.getLong("Ticker")) : null;
        if (center == null || !Offer.loaded(level, center)) {
            if (--unloadedWait > 0) return false;
            return fail("store unloaded timeout");
        }
        if (--wait < 0) {
            return fail(receipt.getBoolean("Confirmed") ? "delivery timeout" : "dispatch uncertain");
        }
        var actual = search.tick(citizen, shopping, center, wait);
        if (!mine(actual)) return false;
        pending = actual;
        lockedAtPickup = citizen.citizenState().fashion().forceFashion();
        opening = 15;
        showPackage(citizen);
        return false;
    }

    private void showPackage(Citizen citizen) {
        citizen.showShoppingVisual(ShoppingVisual.of(pending, ShoppingVisual.Motion.CARRY, 0));
    }

    private boolean open(Citizen citizen, ItemStack actual) {
        if (!mine(actual)) return fail("invalid package");
        var contents = CitizenCheckout.contents(actual, remaining);
        remaining = Objects.requireNonNull(CitizenCheckout.subtract(remaining, contents));
        for (var entry : contents) {
            var stack = entry.stack.copyWithCount(entry.count);
            if (stack.getItem() instanceof GarmentItem) {
                var state = citizen.citizenState();
                var definition = state.loadout().definition(stack).orElse(null);
                if (!lockedAtPickup && definition != null && FashionEvaluator.eligible(citizen, stack, definition.defaultSlot())) {
                    var slot = definition.defaultSlot();
                    state.loadout().setStackInSlot(slot.ordinal(), stack.copyWithCount(1));
                    state.fashion().purchased(slot, Objects.requireNonNull(PurchasedRegisterRef.load(receipt)));
                    citizen.syncState();
                }
            } else if (stack.has(net.minecraft.core.component.DataComponents.FOOD) || stack.getUseAnimation() == UseAnim.DRINK || stack.getUseAnimation() == UseAnim.EAT) {
                for (int i = 0; i < inventory.getSlots() && !stack.isEmpty(); i++) stack = inventory.insertItem(i, stack, false);
            }
        }
        if (!remaining.isEmpty()) return false;
        if (!inventory.getStackInSlot(0).isEmpty()) {
            meal = inventory.extractItem(0, 1, false);
            eating = ShoppingVisual.MEAL_TICKS;
            showMeal(citizen);
            return false;
        }
        return complete();
    }

    private void showMeal(Citizen citizen) {
        var motion = meal.getUseAnimation() == UseAnim.DRINK ? ShoppingVisual.Motion.DRINK : ShoppingVisual.Motion.EAT;
        citizen.showShoppingVisual(ShoppingVisual.of(meal, motion, citizen.level().getGameTime() + eating));
    }

    private boolean eat(Citizen citizen, ServerLevel level) {
        citizen.getNavigation().stop();
        if (citizen.shoppingVisual().item().isEmpty()) showMeal(citizen);
        var visual = citizen.shoppingVisual();
        if (eating % 5 == 0 && !visual.item().isEmpty()) {
            boolean drink = visual.motion() == ShoppingVisual.Motion.DRINK;
            level.playSound(null, citizen.blockPosition(), drink ? SoundEvents.GENERIC_DRINK : SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, .45f, 1);
            var point = citizen.getEyePosition().add(citizen.getLookAngle().scale(.25));
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, visual.item()), point.x, point.y - .15, point.z, 5, .08, .05, .08, .02);
        }
        if (--eating > 0) return false;
        citizen.showShoppingVisual(ShoppingVisual.NONE);
        return complete();
    }

    private boolean complete() {
        clear();
        success = true;
        return true;
    }

    private boolean fail(String reason) {
        clear();
        failure = reason;
        return true;
    }

    void clear() { clear(0); }

    private void clear(int stagger) {
        receipt = new CompoundTag();
        remaining = List.of();
        wait = unloadedWait = 0;
        lockedAtPickup = false;
        pending = meal = ItemStack.EMPTY;
        opening = eating = 0;
        for (int i = 0; i < inventory.getSlots(); i++) inventory.setStackInSlot(i, ItemStack.EMPTY);
        search.reset(stagger);
    }

    CompoundTag save(net.minecraft.core.HolderLookup.Provider registries) {
        var tag = receipt.copy();
        tag.put("Remaining", OrderData.save(registries, remaining));
        tag.put("Inventory", inventory.serializeNBT(registries));
        tag.put("PendingBox", pending.saveOptional(registries));
        tag.putInt("Opening", opening);
        tag.putBoolean("LockedAtPickup", lockedAtPickup);
        tag.put("Meal", meal.saveOptional(registries));
        tag.putInt("Wait", wait);
        tag.putInt("UnloadedWait", unloadedWait);
        tag.putInt("Eating", eating);
        return tag;
    }

    void load(Citizen citizen, CompoundTag tag) {
        receipt = tag.copy();
        remaining = OrderData.read(citizen.registryAccess(), tag.getCompound("Remaining")).stacks();
        var storage = tag.getCompound("Inventory").copy();
        storage.putInt("Size", 9);
        inventory.deserializeNBT(citizen.registryAccess(), storage);
        pending = ItemStack.parseOptional(citizen.registryAccess(), tag.getCompound("PendingBox"));
        opening = tag.getInt("Opening");
        lockedAtPickup = tag.getBoolean("LockedAtPickup");
        meal = ItemStack.parseOptional(citizen.registryAccess(), tag.getCompound("Meal"));
        wait = tag.getInt("Wait");
        unloadedWait = tag.contains("UnloadedWait", CompoundTag.TAG_INT)
                ? tag.getInt("UnloadedWait") : ModConfigs.SERVER.economy.unloadedWaitTicks.get();
        eating = tag.getInt("Eating");
        if (eating > 0 && !tag.contains("Meal") && tag.contains("Previous")) {
            // Older saves temporarily replaced the actual main hand during meals.
            meal = citizen.getMainHandItem();
            citizen.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.parseOptional(citizen.registryAccess(), tag.getCompound("Previous")));
        }
        for (String key : List.of("Remaining", "Inventory", "PendingBox", "Opening", "LockedAtPickup", "Meal", "Previous", "Wait", "UnloadedWait", "Eating"))
            receipt.remove(key);
        success = false;
        failure = "";
        search.reset(citizen.getId());
    }
}
