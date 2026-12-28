package com.rexhub.createapparel.commerce;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.Test;

import static com.rexhub.createapparel.commerce.DistrictEconomy.Rank.*;
import static org.junit.jupiter.api.Assertions.*;

class EconomyTest {
    private final EconomyConfig config;
    EconomyTest() throws ReflectiveOperationException {
        var pair = new ModConfigSpec.Builder().configure(EconomyConfig::new);
        var data = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
        pair.getRight().correct(data);
        var constructor = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructor(
                com.electronwill.nightconfig.core.CommentedConfig.class, java.nio.file.Path.class,
                net.neoforged.fml.config.ModConfig.class);
        constructor.setAccessible(true);
        pair.getRight().acceptConfig((net.neoforged.fml.config.IConfigSpec.ILoadedConfig)
                constructor.newInstance(data, null, null));
        config = pair.getLeft();
    }
    private final Currency spur = new Currency("Spur", 8);
    private DistrictEconomy district() { return new DistrictEconomy(() -> {}, config); }

    @Test void savingAndDeliveryDefaultsAreIndependent() {
        assertEquals(7, config.savingDays.get());
        assertEquals(1200, config.waitTicks.get());
        assertEquals(6000, config.unloadedWaitTicks.get());
        config.unloadedWaitTicks.set(100);
        assertEquals(1200, config.waitTicks.get());
        assertEquals(100, config.unloadedWaitTicks.get());
    }

    @Test void promotionNeedsBothCriteriaAndGraceStartsOverAfterRecovery() {
        var district = district();
        district.update(0, true, 100, spur);
        district.sale(50 * 8, 100);
        assertEquals(IRON, district.rank());
        district.today(3000 * 8, 10);
        assertEquals(COPPER, district.rank());
        district.today(400 * 8, 25);
        assertEquals(GOLD, district.rank());
        district.today(320 * 8, 20);
        district.update(1, true, 20, spur);
        assertEquals(0, district.shortage());
        district.update(2, true, 19, spur);
        assertEquals(1, district.shortage());
        district.update(2, true, 20, spur);
        assertEquals(0, district.shortage());
        for (int day = 3; day < 6; day++) district.update(day, true, 0, spur);
        assertEquals(COPPER, district.rank());
        assertEquals(0, district.shortage());
    }

    @Test void pauseReloadSkipRewindAndSalesExpiry() {
        var district = district();
        district.update(1, true, 100, spur);
        district.sale(24000, 100);
        assertEquals(DIAMOND, district.rank());
        assertEquals(80, district.income());
        district.update(2, false, 100, spur);
        district.update(50, true, 100, spur);
        var saved = district.save();
        district = district();
        district.load(saved);
        var emerald = new Currency("minecraft:emerald", 1);
        district.update(51, true, 100, emerald);
        district.update(41, true, 100, emerald);
        district.update(51, true, 100, emerald);
        assertEquals(3000, district.breakdown()[0]);
        for (int day = 52; day <= 57; day++) district.update(day, true, 100, emerald);
        assertEquals(3000, district.total());
        district.update(70, true, 100, emerald);
        assertEquals(0, district.total());
    }

    @Test void walletKeepsZeroAcrossReloadAndExcessAfterTransfer() {
        var wallet = new Wallet();
        wallet.currency(spur);
        wallet.advance(0, 32, 224);
        assertEquals(32, wallet.balance());
        wallet.set(0);
        var saved = wallet.save();
        wallet = new Wallet();
        wallet.load(saved);
        wallet.advance(25, 32, 224);
        assertEquals(0, wallet.balance());
        wallet.advance(26, 32, 224);
        wallet.advance(26, 32, 224);
        assertEquals(32, wallet.balance());
        wallet.set(300);
        wallet.advance(27, 32, 224);
        assertEquals(300, wallet.balance());
        wallet.set(211);
        wallet.advance(28, 32, 224);
        assertEquals(224, wallet.balance());
    }

    @Test void gaugeRankUsesConfiguredThresholdsAndCurrencyBeforeAndAfterPromotion() {
        var district = district();
        config.days.set(12);
        config.ranks[COPPER.ordinal()].population().set(11);
        var first = new net.minecraft.nbt.CompoundTag();
        district.writeRankInfo(first, 1);
        assertEquals(IRON.ordinal(), first.getInt("Rank"));
        assertEquals(4, first.getLong("RankIncome"));
        assertEquals(11, first.getInt("NextPopulation"));
        assertEquals(100, first.getLong("NextSales"));
        assertEquals(12, first.getInt("RankDays"));

        district.update(0, true, 100, spur);
        for (var rank : values()) {
            district.today((long) rank.sales * spur.scale(), 100);
            var tag = new net.minecraft.nbt.CompoundTag();
            district.writeRankInfo(tag, spur.scale());
            assertEquals(rank.ordinal(), tag.getInt("Rank"));
            assertEquals(district.income(), tag.getLong("RankIncome"));
            if (rank == DIAMOND) {
                assertFalse(tag.contains("NextPopulation"));
                assertFalse(tag.contains("NextSales"));
            } else {
                var next = values()[rank.ordinal() + 1];
                assertEquals((long) next.sales * spur.scale(), tag.getLong("NextSales"));
            }
        }
    }
}
