package com.rexhub.createapparel.client.citizen;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

public enum DistrictRankBadge {
    IRON("stone", 10, 4, 4, 2),
    COPPER("iron"),
    GOLD("gold"),
    EMERALD("emerald"),
    DIAMOND("diamond");

    private static final DistrictRankBadge[] BADGES = values();
    private static final int V = 54;
    private static final int TEXTURE_SIZE = 64;
    public static final int SIZE = 10;
    private final ResourceLocation texture;
    private final int u, width, height, scale;
    private final Component label;

    DistrictRankBadge(String texture) {
        this(texture, 11, 2, 3, 3);
    }

    DistrictRankBadge(String texture, int u, int width, int height, int scale) {
        this.texture = ResourceLocation.withDefaultNamespace("textures/entity/villager/profession_level/" + texture + ".png");
        this.u = u;
        this.width = width;
        this.height = height;
        this.scale = scale;
        label = Component.translatable("screen.createapparel.gauge.rank." + name().toLowerCase(Locale.ROOT));
    }

    public static DistrictRankBadge of(int rank) {
        return rank >= 0 && rank < BADGES.length ? BADGES[rank] : IRON;
    }

    public Component label() { return label; }

    public void render(GuiGraphics gui, int x, int y) {
        int w = width * scale, h = height * scale;
        int left = x + (SIZE - w) / 2, top = y + (SIZE - h) / 2;
        gui.blit(texture, left, top, w, h, u, V, width, height, TEXTURE_SIZE, TEXTURE_SIZE);
    }

    public void render(PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float unit = scale / 16F;
        pose.scale(width * unit, height * unit, 1);
        DistrictGaugeIcon.render(pose, buffers, texture, 0xFFFFFF, light, overlay,
                (float) u / TEXTURE_SIZE, (float) V / TEXTURE_SIZE,
                (float) (u + width) / TEXTURE_SIZE, (float) (V + height) / TEXTURE_SIZE);
    }
}
