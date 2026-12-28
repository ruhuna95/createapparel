package com.rexhub.createapparel.commerce;

public final class ShoppingDecision {
    private ShoppingDecision() {}

    public static double willingness(long cost, long balance) {
        if (cost <= 0 || cost > balance) return 0;
        if (cost <= balance / 10) return 1;
        if (cost <= balance / 4) return .8;
        if (cost <= balance / 2) return .5;
        if (cost <= balance / 4 * 3 + balance % 4 * 3 / 4) return .25;
        return .1;
    }

    public static double premium(long price, long recommended, double exponent) {
        if (recommended <= 0 || price <= 0) return 0;
        return price <= recommended ? 1 : Math.pow((double) recommended / price, exponent);
    }
}
