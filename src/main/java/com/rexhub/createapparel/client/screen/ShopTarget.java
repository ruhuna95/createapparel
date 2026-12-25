package com.rexhub.createapparel.client.screen;

import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.entity.MannequinInteraction;
import com.rexhub.createapparel.entity.MannequinPicking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = "createapparel", value = Dist.CLIENT)
public final class ShopTarget {
    private static final ShopTradePreview TRADE = new ShopTradePreview();
    @Nullable private static MannequinInteraction.HitPart part;
    private static int id;
    @Nullable private static Vec3 point;

    private ShopTarget() {}

    // Forge downgrades hits beyond entity reach to a miss at the same point.
    public static void remember(@Nullable EntityHitResult hit) {
        point = null;
        part = null;
        if (hit instanceof MannequinPicking.PartHit picked && hit.getEntity() instanceof Mannequin model
                && model.mannequinState().display().active()) {
            part = picked.part();
            id = model.getId();
            point = hit.getLocation();
        }
    }

    @SubscribeEvent
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.player.isSpectator() || mc.level == null
                || mc.gameMode == null || mc.hitResult == null || mc.getCameraEntity() != mc.player) return;
        var model = targeted(mc);
        if (model != null && mc.hitResult.getType() == HitResult.Type.MISS) {
            mc.gameMode.interactAt(mc.player, model, new EntityHitResult(model, point), InteractionHand.MAIN_HAND);
            event.setCanceled(true);
        } else if (RackPriceOverlay.press(mc)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @Nullable
    private static Mannequin targeted(Minecraft mc) {
        if (point == null || mc.hitResult == null || !point.equals(mc.hitResult.getLocation())
                || mc.level == null || mc.player == null || mc.getCameraEntity() != mc.player
                || !(mc.level.getEntity(id) instanceof Mannequin model) || !model.mannequinState().display().active()) return null;
        if (mc.hitResult.getType() != HitResult.Type.MISS
                && !(mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == model)) return null;
        double reach = mc.player.getBlockReach();
        return point.distanceToSqr(mc.player.getEyePosition()) <= reach * reach ? model : null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        var model = mc.screen == null && !mc.options.hideGui && mc.player != null && !mc.player.isSpectator()
                ? targeted(mc) : null;
        if (model != null && part != null) {
            var state = model.mannequinState();
            var slot = MannequinInteraction.clickedSlot(model.variant(), part, state.loadout());
            if (slot.isPresent()) {
                var offers = state.display().offers(model.blockPosition(), slot.get().ordinal());
                if (!offers.isEmpty()) {
                    TRADE.show(offers.get(0));
                    return;
                }
            }
        }
        TRADE.clear();
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var model = targeted(mc);
        if (mc.screen != null || mc.options.hideGui || model == null || !TRADE.belongsTo(model.getUUID())) return;
        var gui = event.getGuiGraphics();
        TRADE.render(gui, gui.guiWidth() / 2, gui.guiHeight() - 100);
    }
}
