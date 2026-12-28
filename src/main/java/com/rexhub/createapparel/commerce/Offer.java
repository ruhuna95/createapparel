package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.fashion.FashionWorldIndex;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
import com.simibubi.create.content.logistics.tableCloth.TableClothBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public record Offer(PurchasedRegisterRef source, UUID owner, BlockPos ticker, String address,
                    List<BigItemStack> goods, ItemStack payment, int amount) {
    public static List<Offer> nearby(ServerLevel level, Vec3 point, int radius) {
        List<Offer> offers = new ArrayList<>();
        for (var pos : FashionWorldIndex.get(level).displays(point, radius)) offers.addAll(at(level, pos));
        for (var mannequin : level.getEntitiesOfClass(Mannequin.class, new AABB(BlockPos.containing(point)).inflate(radius)))
            if (mannequin.position().distanceToSqr(point) <= radius * radius) offers.addAll(from(mannequin));
        return offers;
    }

    public static List<Offer> from(Mannequin mannequin) {
        return mannequin.mannequinState().display().offers(mannequin.registryAccess(), mannequin.blockPosition());
    }

    public static List<Offer> at(ServerLevel level, BlockPos pos) {
        if (!loaded(level, pos)) return List.of();
        var block = level.getBlockEntity(pos);
        if (block instanceof ClothingRackBlockEntity rack) return rack.display().offers(level.registryAccess(), pos);
        if (!(block instanceof TableClothBlockEntity cloth) || !cloth.isShop() || cloth.owner == null) return List.of();
        var target = cloth.requestData.targetOffset().offset(pos);
        if (!loaded(level, target) || !(level.getBlockEntity(target) instanceof StockTickerBlockEntity ticker)) return List.of();
        var data = cloth.getPersistentData();
        if (!data.hasUUID("ApparelDisplay")) {
            data.putUUID("ApparelDisplay", UUID.randomUUID());
            cloth.setChanged();
        }
        var source = new PurchasedRegisterRef(data.getUUID("ApparelDisplay"), ticker.behaviour.freqId, 0, level.dimension().location(), pos);
        return List.of(new Offer(source, cloth.owner, target, cloth.requestData.encodedTargetAddress(),
                cloth.requestData.encodedRequest().stacks(), cloth.getPaymentItem(), cloth.getPaymentAmount()));
    }

    public static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public Optional<StockTickerBlockEntity> station(ServerLevel level) {
        if (loaded(level, ticker) && level.getBlockEntity(ticker) instanceof StockTickerBlockEntity be
                && level.dimension().location().equals(source.dimension()) && source.network().equals(be.behaviour.freqId)) return Optional.of(be);
        return Optional.empty();
    }

    static boolean neighborsLoaded(ServerLevel level, BlockPos pos) {
        return loaded(level, pos.north()) && loaded(level, pos.south()) && loaded(level, pos.east()) && loaded(level, pos.west());
    }

    public boolean stocked(ServerLevel level) {
        return availability(level) == ShopCheck.OK;
    }

    ShopCheck availability(ServerLevel level) {
        if (payment.isEmpty() || amount <= 0) return ShopCheck.NO_PRICE;
        if (goods.isEmpty()) return ShopCheck.STALE;
        var be = station(level).orElse(null);
        if (be == null || !neighborsLoaded(level, ticker)) return ShopCheck.NO_TICKER;
        if (!be.isKeeperPresent()) return ShopCheck.NO_KEEPER;
        var stock = be.getRecentSummary();
        return goods.stream().allMatch(entry -> entry.count > 0 && stock.getCountOf(entry.stack) >= entry.count)
                ? ShopCheck.OK : ShopCheck.OUT_OF_STOCK;
    }

    boolean containsGarment() {
        return goods.stream().anyMatch(entry -> entry.stack.getItem() instanceof com.rexhub.createapparel.garment.GarmentItem);
    }
}
