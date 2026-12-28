package com.rexhub.createapparel.commerce;

import com.simibubi.create.content.logistics.packager.InventorySummary;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public final class Sales {
    private Sales() {}

    public static long record(ServerLevel level, BlockPos pos, InventorySummary payment) {
        var currency = Currency.current();
        long amount = 0;
        for (var entry : payment.getStacksByCount())
            amount = Math.addExact(amount, currency.value(entry.stack, entry.count));
        record(level, pos, amount);
        return amount;
    }

    public static void record(ServerLevel level, BlockPos pos, long amount) {
        if (amount <= 0) return;
        var manager = com.rexhub.createapparel.citizen.population.CitizenPopulationManager.get(level);
        var district = manager.physicalDistrict(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        if (district != null) manager.economy(district).sale(amount, manager.data().population(district.districtId()));
    }
}
