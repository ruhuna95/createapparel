package com.rexhub.createapparel.commerce;

import net.minecraftforge.common.ForgeConfigSpec;

public final class EconomyConfig {
    static final int MAX_SCALE = 1_000_000;
    public final ForgeConfigSpec.ConfigValue<String> currencyItem;
    public final ForgeConfigSpec.IntValue currencyAmount, spurs;

    public final java.util.Map<String, ForgeConfigSpec.DoubleValue> costs = new java.util.LinkedHashMap<>();
    public final java.util.Map<String, ForgeConfigSpec.IntValue> multipliers = new java.util.LinkedHashMap<>();

    public record Threshold(ForgeConfigSpec.IntValue population, ForgeConfigSpec.IntValue sales, ForgeConfigSpec.IntValue income) {}
    public final Threshold[] ranks = new Threshold[5];
    public final ForgeConfigSpec.IntValue days, grace, walletDays, savingDays, missingDays;
    public final ForgeConfigSpec.IntValue waitTicks, unloadedWaitTicks, searchInterval, searchRadius, searchHeight;
    public final ForgeConfigSpec.DoubleValue savingChance, premiumExponent;

    public EconomyConfig(ForgeConfigSpec.Builder builder) {
        builder.push("economy");
        currencyItem = builder.define("currencyItem", "minecraft:emerald");
        currencyAmount = builder.defineInRange("currencyAmount", 1, 1, MAX_SCALE);
        builder.push("numismatics");
        spurs = builder.defineInRange("currencyAmount", 8, 1, MAX_SCALE);
        builder.pop();
        builder.push("materials");
        GarmentPrices.DEFAULTS.forEach((name, price) -> costs.put(name, builder.defineInRange(name, price, 0.0001, 100000.0)));
        builder.pop();
        builder.push("processing");
        GarmentPrices.MULTIPLIERS.forEach((name, factor) -> multipliers.put(name, builder.defineInRange(name, factor, 1, 100)));
        builder.pop();
        builder.push("district");
        days = builder.defineInRange("salesDays", 7, 1, 90);
        grace = builder.defineInRange("graceDays", 3, 1, 90);
        walletDays = builder.defineInRange("walletDays", 7, 1, 90);
        for (var rank : DistrictEconomy.Rank.values()) {
            builder.push(rank.name().toLowerCase(java.util.Locale.ROOT));
            ranks[rank.ordinal()] = new Threshold(builder.defineInRange("population", rank.population, 0, 1000000),
                    builder.defineInRange("sales", rank.sales, 0, 100000000),
                    builder.defineInRange("income", rank.income, 1, 1000000));
            builder.pop();
        }
        builder.pop();
        builder.push("shopping");
        savingDays = builder.defineInRange("savingDays", 7, 1, 90);
        missingDays = builder.defineInRange("missingDays", 2, 1, 90);
        savingChance = builder.defineInRange("generalSavingChance", .1, 0, 1);
        premiumExponent = builder.defineInRange("premiumExponent", 1.0, 0, 5);
        waitTicks = builder.defineInRange("deliveryWaitTicks", 1200, 20, 72000);
        unloadedWaitTicks = builder.defineInRange("deliveryUnloadedWaitTicks", 6000, 20, 72000);
        searchInterval = builder.defineInRange("searchInterval", 20, 1, 200);
        searchRadius = builder.defineInRange("searchRadius", 8, 1, 32);
        searchHeight = builder.defineInRange("searchHeight", 3, 1, 16);
        builder.pop(2);
    }
}
