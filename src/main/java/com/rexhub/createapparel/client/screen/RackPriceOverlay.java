package com.rexhub.createapparel.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.client.renderer.HangerDisplay;
import com.rexhub.createapparel.commerce.Offer;
import com.rexhub.createapparel.commerce.ShopInteraction;
import com.rexhub.createapparel.commerce.ShopInteraction.Action;
import com.rexhub.createapparel.commerce.ShopList;
import com.rexhub.createapparel.init.ModItems;
import com.rexhub.createapparel.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

import javax.annotation.Nullable;

@net.neoforged.fml.common.EventBusSubscriber(modid = "createapparel", value = Dist.CLIENT)
public final class RackPriceOverlay {
    private static final ShopPriceTag TAG = new ShopPriceTag();
    private static final ShopTradePreview TRADE = new ShopTradePreview();
    private static ClothingRackBlockEntity rack;
    private static Offer offer;
    private static Offer pressed;
    private static int heldTicks;
    private static boolean editing;

    private RackPriceOverlay() {}

    public static void renderTag(ClothingRackBlockEntity target, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (target != rack || offer == null || pointed(Minecraft.getInstance()) != rack) return;
        pose.pushPose();
        HangerDisplay.orient(pose, target.getBlockState().getValue(ClothingRackBlock.FACING));
        TAG.drawOnRack(pose, buffer, light, overlay, offer, editing);
        pose.popPose();
    }

    @Nullable
    private static ClothingRackBlockEntity pointed(Minecraft mc) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        var state = mc.level.getBlockState(hit.getBlockPos());
        if (!(state.getBlock() instanceof ClothingRackBlock)) return null;
        var lower = ClothingRackBlock.lowerPos(hit.getBlockPos(), state);
        return mc.level.getBlockEntity(lower) instanceof ClothingRackBlockEntity target && target.display().active() ? target : null;
    }

    private static boolean hitsTag(Minecraft mc, ClothingRackBlockEntity target) {
        if (mc.player == null || mc.hitResult == null || target.isRemoved()) return false;
        var state = target.getBlockState();
        var facing = state.getValue(ClothingRackBlock.FACING);
        var center = Vec3.atBottomCenterOf(target.getBlockPos()).add(0, ShopPriceTag.CENTER_Y, 0)
                .relative(facing, ShopPriceTag.FRONT);
        var start = mc.player.getEyePosition();
        var end = mc.hitResult.getLocation();
        boolean alongX = facing.getStepX() != 0;
        return new AABB(center, center).inflate(alongX ? .04 : .25, .25, alongX ? .25 : .04)
                .clip(start, end).isPresent();
    }

    private static boolean canEdit(Minecraft mc, ClothingRackBlockEntity target, Offer selected) {
        return mc.player != null && !mc.player.isShiftKeyDown() && !mc.player.getMainHandItem().is(ModItems.SMART_PHONE.get())
                && selected.owner().equals(mc.player.getUUID()) && hitsTag(mc, target);
    }

    static boolean press(Minecraft mc) {
        var target = pointed(mc);
        if (target == null || mc.options.hideGui) return false;
        var offers = target.display().offers(target.getLevel().registryAccess(), target.getBlockPos());
        if (offers.isEmpty() || !canEdit(mc, target, offers.get(0))) return false;
        if (pressed == null) {
            pressed = offers.get(0);
            heldTicks = 0;
        }
        return true;
    }

    private static void clear() {
        TRADE.clear();
        rack = null;
        pressed = offer = null;
        editing = false;
    }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.isSpectator() || mc.options.hideGui || mc.screen != null
                || mc.getCameraEntity() != mc.player) {
            clear();
            return;
        }
        var target = pointed(mc);
        if (target == null || !ShopInteraction.inReach(mc.player, ShopInteraction.rackBounds(target.getBlockPos()))) {
            clear();
            return;
        }
        var offers = target.display().offers(target.getLevel().registryAccess(), target.getBlockPos());
        if (offers.isEmpty()) {
            clear();
            return;
        }
        rack = target;
        offer = offers.get(0);
        editing = canEdit(mc, rack, offer);
        if (!editing) TRADE.show(offer);
        if (pressed == null) return;
        if (!editing || !pressed.source().equals(offer.source())) pressed = null;
        else if (!mc.options.keyUse.isDown()) {
            ModNetwork.shop(new Action(ShopList.quote(net.minecraft.client.Minecraft.getInstance().level.registryAccess(), pressed), Action.SET_FROM_HAND, 0));
            pressed = null;
        } else if (++heldTicks >= ShopPriceScreen.HOLD_TICKS && !pressed.payment().isEmpty()) {
            mc.setScreen(new ShopPriceScreen(pressed, null));
            pressed = null;
        }
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (rack == null || mc.options.hideGui || mc.screen != null || pointed(mc) != rack) return;
        var gui = event.getGuiGraphics();
        if (editing) ShopPriceTag.tip(gui, offer, gui.guiHeight() - 111, true);
        else TRADE.render(gui, gui.guiWidth() / 2, gui.guiHeight() - 100);
    }
}
