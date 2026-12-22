package com.rexhub.createapparel.client.renderer;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.List;

public final class PlayerApparelLayers {
    private PlayerApparelLayers() {
    }

    public static void add(PlayerRenderer renderer) {
        List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>> layers = layers(renderer);
        int firstArmorLayer = 0;
        while (firstArmorLayer < layers.size()
                && !(layers.get(firstArmorLayer) instanceof HumanoidArmorLayer<?, ?, ?>)) {
            firstArmorLayer++;
        }
        layers.add(firstArmorLayer, new PlayerApparelLayer(renderer));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>> layers(
            PlayerRenderer renderer
    ) {
        List<?> layers = ObfuscationReflectionHelper.getPrivateValue(
                LivingEntityRenderer.class,
                renderer,
                "f_115291_"
        );
        if (layers == null) {
            throw new IllegalStateException("Unable to access player render layers");
        }
        return (List) layers;
    }
}
