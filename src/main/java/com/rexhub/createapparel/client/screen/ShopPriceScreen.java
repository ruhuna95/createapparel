package com.rexhub.createapparel.client.screen;

import com.rexhub.createapparel.commerce.Offer;
import com.rexhub.createapparel.commerce.ShopInteraction.Action;
import com.rexhub.createapparel.commerce.ShopList;
import com.rexhub.createapparel.network.ModNetwork;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;

final class ShopPriceScreen extends ValueSettingsScreen {
    static final int HOLD_TICKS = 5;
    private final Offer offer;
    @Nullable private final Screen parent;

    ShopPriceScreen(Offer offer, @Nullable Screen parent) {
        super(offer.source().lastKnownPos(), new ValueSettingsBoard(CreateLang.translateDirect("table_cloth.price_per_order"),
                100, 10, CreateLang.translatedOptions("table_cloth", "amount"),
                new ValueSettingsFormatter(value -> Component.literal(Integer.toString(Math.max(1, value.value()))))),
                new ValueSettings(0, Mth.clamp(offer.amount(), 1, 100)), ignored -> {}, 0);
        this.offer = offer;
        this.parent = parent;
    }

    @Override
    protected void saveAndClose(double x, double y) {
        int amount = Math.max(1, getClosestCoordinate((int) x, (int) y).value());
        ModNetwork.shop(new Action(ShopList.quote(net.minecraft.client.Minecraft.getInstance().level.registryAccess(), offer), Action.SET_AMOUNT, amount));
        onClose();
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
