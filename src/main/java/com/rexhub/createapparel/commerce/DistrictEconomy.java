package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.config.ModConfigs;
import net.minecraft.nbt.CompoundTag;
import java.util.Arrays;

public final class DistrictEconomy {
    public enum Rank {
        IRON(0, 0, 4), COPPER(10, 100, 5), GOLD(25, 400, 6), EMERALD(50, 1200, 8), DIAMOND(100, 3000, 10);
        final int population, sales, income;
        Rank(int population, int sales, int income) {
            this.population = population;
            this.sales = sales;
            this.income = income;
        }
    }
    private static final Rank[] RANKS = Rank.values();
    private long[] buckets = new long[7];
    private long lastDay = Long.MIN_VALUE;
    private boolean running;
    private int rank, shortage;
    private Currency currency;
    private final Runnable dirty;
    private final EconomyConfig config;

    public DistrictEconomy(Runnable dirty) {
        this(dirty, ModConfigs.SERVER.economy);
    }

    DistrictEconomy(Runnable dirty, EconomyConfig config) {
        this.dirty = dirty;
        this.config = config;
    }

    public long total() { return Arrays.stream(buckets).reduce(0L, Math::addExact); }
    public long[] breakdown() { return buckets.clone(); }
    public Rank rank() { return RANKS[rank]; }
    public void writeRankInfo(CompoundTag tag, int scale) {
        tag.putInt("Rank", rank);
        tag.putLong("RankIncome", (long) config.ranks[rank].income().get() * scale);
        if (rank + 1 < RANKS.length) {
            var next = config.ranks[rank + 1];
            tag.putInt("RankDays", config.days.get());
            tag.putInt("NextPopulation", next.population().get());
            tag.putLong("NextSales", (long) next.sales().get() * scale);
        }
    }

    public int shortage() { return shortage; }
    public long income() { return (long) config.ranks[rank].income().get() * currency.scale(); }
    public long cap() { return income() * config.walletDays.get(); }
    public int maintainPopulation() { return (config.ranks[rank].population().get() * 4 + 4) / 5; }
    public long maintainSales() { return ((long) config.ranks[rank].sales().get() * currency.scale() * 4 + 4) / 5; }
    public void pause() { running = false; }

    public void update(long day, boolean active, int population, Currency current) {
        if (!current.equals(currency)) {
            if (currency != null) {
                var converted = Arrays.stream(buckets).map(value -> current.convert(value, currency)).toArray();
                Arrays.stream(converted).reduce(0L, Math::addExact);
                buckets = converted;
            }
            currency = current;
            dirty.run();
        }
        if (buckets.length != config.days.get()) {
            buckets = Arrays.copyOf(buckets, config.days.get());
            dirty.run();
        }
        boolean boundary = running && active && day > lastDay;
        running = active;
        if (active && day > lastDay) {
            lastDay = day;
            dirty.run();
        }
        if (boundary) {
            System.arraycopy(buckets, 0, buckets, 1, buckets.length - 1);
            buckets[0] = 0;
        }
        evaluate(population, boundary);
    }

    public boolean canSetToday(long amount) {
        return amount >= 0 && amount <= currency.maxConvertible() - (total() - buckets[0]);
    }

    public void sale(long amount, int population) {
        if (amount <= 0) return;
        if (amount > currency.maxConvertible() - total()) {
            com.mojang.logging.LogUtils.getLogger().warn("Sales exceed the currency conversion limit");
            return;
        }
        today(buckets[0] + amount, population);
    }

    public void today(long amount, int population) {
        if (amount < 0) throw new IllegalArgumentException("Negative sales");
        Math.addExact(total() - buckets[0], amount);
        buckets[0] = amount;
        dirty.run();
        evaluate(population, false);
    }

    private void evaluate(int population, boolean boundary) {
        long sales = total();
        int before = rank, old = shortage;
        for (int i = RANKS.length - 1; i > rank; i--) {
            var threshold = config.ranks[i];
            if (population >= threshold.population().get() && sales >= (long) threshold.sales().get() * currency.scale()) {
                rank = i;
                shortage = 0;
                break;
            }
        }
        if (rank == 0 || population >= maintainPopulation() && sales >= maintainSales()) shortage = 0;
        else if (boundary && ++shortage >= config.grace.get()) {
            rank--;
            shortage = 0;
        }
        if (old != shortage || before != rank) dirty.run();
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        if (currency != null) currency.save(tag);
        tag.putLongArray("Sales", buckets);
        tag.putInt("Rank", rank);
        tag.putInt("Shortage", shortage);
        tag.putLong("Day", lastDay);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (!tag.contains("EconomyVersion")) return;
        var saved = tag.getLongArray("Sales");
        buckets = Arrays.copyOf(saved, Math.min(90, Math.max(1, saved.length)));
        rank = Math.max(0, Math.min(tag.getInt("Rank"), RANKS.length - 1));
        shortage = Math.max(0, tag.getInt("Shortage"));
        lastDay = tag.getLong("Day");
        currency = Currency.read(tag);
        running = false;
    }
}
