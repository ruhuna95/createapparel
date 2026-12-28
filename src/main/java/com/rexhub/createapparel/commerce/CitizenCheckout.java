package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.entity.Citizen;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour.RequestType;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.*;

public final class CitizenCheckout {
    static final String TRANSACTION = "ApparelTransaction";
    private static final ThreadLocal<Dispatch> ACTIVE = new ThreadLocal<>();
    private record Dispatch(UUID transaction, int order, List<BigItemStack> outstanding) {}
    private CitizenCheckout() {}

    public static void label(ItemStack box, int order) {
        var current = ACTIVE.get();
        if (current == null || current.order != order) return;
        var after = subtract(current.outstanding, contents(box, current.outstanding));
        if (after == null) return;
        current.outstanding.clear();
        current.outstanding.addAll(after);
        com.rexhub.createapparel.item.ItemData.update(box, tag -> tag.putUUID(TRANSACTION, current.transaction));
    }

    public static void inherit(List<ItemStack> fragments, List<BigItemStack> outputs, int order) {
        if (fragments == null || fragments.isEmpty()) return;
        var tag = com.rexhub.createapparel.item.ItemData.read(fragments.get(0));
        if (tag == null || !tag.hasUUID(TRANSACTION)) return;
        UUID transaction = tag.getUUID(TRANSACTION);
        for (var fragment : fragments) {
            var data = com.rexhub.createapparel.item.ItemData.read(fragment);
            if (data == null || !data.hasUUID(TRANSACTION) || !transaction.equals(data.getUUID(TRANSACTION))) return;
        }
        for (var output : outputs)
            if (PackageItem.getOrderId(output.stack) == order) com.rexhub.createapparel.item.ItemData.update(output.stack, data -> data.putUUID(TRANSACTION, transaction));
    }

    private static ItemStack payload(ItemStack box) {
        var copy = box.copyWithCount(1);
        copy.remove(com.simibubi.create.AllDataComponents.PACKAGE_ADDRESS);
        copy.remove(com.simibubi.create.AllDataComponents.PACKAGE_ORDER_DATA);
        com.rexhub.createapparel.item.ItemData.update(copy, data -> data.remove(TRANSACTION));
        return copy;
    }

    static List<BigItemStack> contents(ItemStack box, List<BigItemStack> expected) {
        for (var entry : expected) {
            if (PackageItem.isPackage(entry.stack) && ItemStack.isSameItemSameComponents(payload(entry.stack), payload(box)))
                return List.of(new BigItemStack(entry.stack.copy(), 1));
        }
        var inventory = PackageItem.getContents(box);
        var items = new ArrayList<BigItemStack>();
        for (int i = 0; i < inventory.getSlots(); i++) {
            var stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) items.add(new BigItemStack(stack.copyWithCount(1), stack.getCount()));
        }
        return items;
    }

    @javax.annotation.Nullable
    static List<BigItemStack> subtract(List<BigItemStack> expected, List<BigItemStack> actual) {
        if (actual.isEmpty()) return null;
        var result = new ArrayList<BigItemStack>();
        for (var entry : expected) result.add(new BigItemStack(entry.stack.copy(), entry.count));
        for (var item : actual) {
            int needed = item.count;
            if (needed < 1 || item.stack.isEmpty()) return null;
            for (var entry : result) {
                if (!ItemStack.isSameItemSameComponents(entry.stack, item.stack)) continue;
                int taken = Math.min(needed, entry.count);
                entry.count -= taken;
                needed -= taken;
                if (needed == 0) break;
            }
            if (needed != 0) return null;
        }
        result.removeIf(entry -> entry.count == 0);
        return result;
    }

    private record Deposit(int slot, int count) {}

    private static List<Deposit> plan(IItemHandler inventory, ItemStack coin, int count) {
        List<Deposit> slots = new ArrayList<>();
        for (int i = 0; i < inventory.getSlots() && count > 0; i++) {
            int amount = Math.min(count, Math.min(coin.getMaxStackSize(), inventory.getSlotLimit(i)));
            int accepted = amount - inventory.insertItem(i, coin.copyWithCount(amount), true).getCount();
            if (accepted <= 0) continue;
            slots.add(new Deposit(i, accepted));
            count -= accepted;
        }
        return count == 0 ? slots : List.of();
    }

    static boolean order(Citizen citizen, Offer offer, Delivery delivery) {
        ServerLevel level = (ServerLevel) citizen.level();
        var ticker = offer.station(level).orElse(null);
        if (ticker == null || ACTIVE.get() != null || offer.amount() < 1 || offer.goods().isEmpty()) return false;
        if (citizen.citizenState().fashion().forceFashion() && offer.containsGarment()) return false;
        var currency = Currency.current();
        citizen.wallet().currency(currency);
        long price = currency.value(offer.payment(), offer.amount());
        if (price <= 0 || price > citizen.wallet().balance()) return false;
        var inventory = ticker.getReceivedPaymentsHandler();
        var deposits = plan(inventory, offer.payment(), offer.amount());
        if (deposits.isEmpty()) return false;
        var stock = ticker.getAccurateSummary();
        for (var entry : offer.goods())
            if (entry.count <= 0 || entry.count > stock.getCountOf(entry.stack)) return false;
        var order = PackageOrderWithCrafts.simple(offer.goods());
        var requests = LogisticsManager.findPackagersForRequest(offer.source().network(), order, null, offer.address());
        if (requests.isEmpty()) return false;
        int number = requests.values().iterator().next().orderId();
        if (number == -1) return false;
        for (var packager : requests.keySet()) if (packager.isTooBusyFor(RequestType.PLAYER)) return false;
        List<BigItemStack> assigned = new ArrayList<>();
        for (var request : requests.values()) {
            if (request.orderId() != number || !offer.address().equals(request.address())) return false;
            assigned.add(new BigItemStack(request.item(), request.getCount()));
        }
        var remainder = subtract(offer.goods(), assigned);
        if (remainder == null || !remainder.isEmpty()) return false;
        var inserted = new ArrayList<Deposit>();
        for (var deposit : deposits) {
            var rest = inventory.insertItem(deposit.slot, offer.payment().copyWithCount(deposit.count), false);
            int taken = deposit.count - rest.getCount();
            if (taken > 0) inserted.add(new Deposit(deposit.slot, taken));
            if (rest.isEmpty()) continue;
            for (var own : inserted) inventory.extractItem(own.slot, own.count, false);
            return false;
        }
        UUID id = UUID.randomUUID();
        citizen.wallet().set(citizen.wallet().balance() - price);
        Sales.record(level, offer.ticker(), price);
        delivery.begin(citizen, offer, id, number, currency, price);
        var dispatch = new Dispatch(id, number, new ArrayList<>(offer.goods()));
        ACTIVE.set(dispatch);
        try {
            LogisticsManager.performPackageRequests(requests);
            ticker.notifyUpdate();
            if (dispatch.outstanding.isEmpty()) delivery.confirm();
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("Uncertain dispatch {} order {}", id, number, e);
        } finally {
            ACTIVE.remove();
        }
        return true;
    }
}
