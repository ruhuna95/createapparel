package com.rexhub.createapparel.commerce;

import net.minecraft.nbt.CompoundTag;

public final class Wallet {
    private boolean initialized;
    private Currency currency;
    private long amount;
    private long highDay = Long.MIN_VALUE;
    private boolean loaded;

    public long balance() { return amount; }

    public void currency(Currency current) {
        if (currency != null && !current.equals(currency)) amount = current.convert(amount, currency);
        currency = current;
    }

    public void set(long value) {
        if (value < 0) throw new IllegalArgumentException("Negative balance");
        initialized = true;
        amount = value;
    }

    public boolean advance(long day, long income, long cap) {
        boolean grant = loaded && day > highDay;
        loaded = true;
        highDay = Math.max(day, highDay);
        if (income <= 0) return false;
        if (!initialized) {
            set(income);
            return false;
        }
        if (grant && amount < cap) amount += Math.min(income, cap - amount);
        return grant;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        if (currency != null) currency.save(tag);
        tag.putBoolean("Initialized", initialized);
        tag.putLong("Balance", amount);
        tag.putLong("HighDay", highDay);
        return tag;
    }

    public void load(CompoundTag tag) {
        initialized = tag.getBoolean("Initialized");
        amount = Math.max(0, tag.getLong("Balance"));
        highDay = tag.contains("HighDay") ? tag.getLong("HighDay") : Long.MIN_VALUE;
        currency = tag.contains("Scale") ? Currency.read(tag) : null;
        loaded = false;
    }
}
