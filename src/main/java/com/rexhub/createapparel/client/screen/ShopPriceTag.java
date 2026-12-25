package com.rexhub.createapparel.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rexhub.createapparel.commerce.Offer;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxRenderer;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class ShopPriceTag {
    private static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath("createapparel", "textures/gui/price_tag.png");
    private static final int GUI_SCALE = 48;
    private static final float FLAT_ITEM_SCALE = GUI_SCALE * .5f * (.5f + 1f / 64) / 16;
    static final int WIDTH = 6 * GUI_SCALE / 16, HEIGHT = 8 * GUI_SCALE / 16;
    static final float CENTER_Y = 17f / 16;
    static final float FRONT = .5f;
    private static final AABB BOX = new AABB(Vec3.ZERO, Vec3.ZERO).inflate(.25);
    private ValueBox.ItemValueBox valueBox;
    private ItemStack payment = ItemStack.EMPTY;
    private int amount;

    private void update(Offer offer) {
        if (valueBox != null && amount == offer.amount() && ItemStack.matches(payment, offer.payment())) return;
        amount = offer.amount();
        payment = offer.payment();
        var count = Component.literal(payment.isEmpty() || amount < 1 ? "" : Integer.toString(amount));
        valueBox = new ValueBox.ItemValueBox(Component.empty(), BOX, offer.source().lastKnownPos(), payment, count);
    }

    void draw(GuiGraphics gui, int x, int y, Offer offer, boolean active) {
        update(offer);
        var pose = gui.pose();
        pose.pushPose();
        pose.translate(x, y, 220);
        gui.blit(PAPER, 0, 0, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);
        pose.translate(WIDTH / 2f, HEIGHT / 2f, 1);
        boolean flat = !payment.isEmpty() && amount > 0
                && !Minecraft.getInstance().getItemRenderer().getModel(payment, null, null, 0).isGui3d();
        if (flat) {
            pose.pushPose();
            pose.scale(FLAT_ITEM_SCALE, FLAT_ITEM_SCALE, FLAT_ITEM_SCALE);
            pose.translate(0, 0, -150);
            gui.renderItem(payment, -8, -8);
            pose.popPose();
        }
        pose.scale(-GUI_SCALE, -GUI_SCALE, -GUI_SCALE);
        drawValue(pose, gui.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, active, !flat);
        gui.flush();
        pose.popPose();
    }

    static void tip(GuiGraphics gui, Offer offer, int y, boolean admin) {
        var font = Minecraft.getInstance().font;
        int center = gui.guiWidth() / 2;
        gui.drawCenteredString(font, CreateLang.translateDirect("table_cloth.price_per_order"), center, y, 0xFBDC7D);
        if (admin) {
            boolean empty = offer.payment().isEmpty();
            gui.drawCenteredString(font, CreateLang.translateDirect(empty ? "logistics.filter.click_to_set"
                    : "logistics.filter.click_to_replace"), center, y + 12, 0xFFFFFF);
            if (!empty) gui.drawCenteredString(font, CreateLang.translateDirect("logistics.filter.hold_to_set_amount"),
                    center, y + 24, 0xFFFFFF);
        } else if (!offer.payment().isEmpty() && offer.amount() > 0) {
            gui.drawCenteredString(font, Component.literal(offer.amount() + " × ").append(offer.payment().getHoverName()),
                    center, y + 12, 0xFFFFFF);
        }
    }

    void drawOnRack(PoseStack pose, MultiBufferSource buffers, int light, int overlay, Offer offer, boolean active) {
        update(offer);
        pose.translate(.5, CENTER_Y, .5 - FRONT);
        var vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(PAPER));
        float w = 3f / 16, h = 4f / 16;
        corner(vertices, pose, w, h, 0, 0, light, overlay);
        corner(vertices, pose, -w, h, 1, 0, light, overlay);
        corner(vertices, pose, -w, -h, 1, 1, light, overlay);
        corner(vertices, pose, w, -h, 0, 1, light, overlay);
        drawValue(pose, buffers, light, overlay, active, true);
    }

    private void drawValue(PoseStack pose, MultiBufferSource buffers, int light, int overlay, boolean active, boolean drawItem) {
        pose.scale(.5f, .5f, .5f);
        if (drawItem && !payment.isEmpty() && amount > 0) {
            pose.pushPose();
            ValueBoxRenderer.renderItemIntoValueBox(payment, pose, buffers, light, overlay);
            pose.popPose();
        }
        // Match Create's ValueBox transform without retaining a fading world outline.
        if (active) {
            pose.pushPose();
            pose.scale(-2.01f, -2.01f, 2.01f);
            pose.translate(-.5, -.5, -.5 / 16);
            valueBox.getOutline().render(pose, buffers, 0xFFFFFF);
            pose.popPose();
        }
        pose.scale(-1f / 64, -1f / 64, -1f / 64);
        valueBox.renderContents(pose, buffers);
    }

    private static void corner(VertexConsumer vertices, PoseStack pose, float x, float y, float u, float v, int light, int overlay) {
        vertices.vertex(pose.last().pose(), x, y, -.5f / 16).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(overlay).uv2(light).normal(pose.last().normal(), 0, 0, -1).endVertex();
    }
}
