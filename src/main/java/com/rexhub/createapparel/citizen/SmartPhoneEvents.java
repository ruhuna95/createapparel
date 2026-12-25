package com.rexhub.createapparel.citizen;

import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.item.SmartPhoneItem;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CreateApparel.MOD_ID)
public final class SmartPhoneEvents {
    private SmartPhoneEvents() { }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        var stack = event.getEntity().getItemInHand(event.getHand());
        if (stack.getItem() instanceof SmartPhoneItem phone) {
            phone.interact(event);
        }
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void specific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!(event.getTarget() instanceof com.rexhub.createapparel.entity.Citizen citizen) || !citizen.onCreateSeat()) return;
        var player = event.getEntity();
        if (event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !player.isHolding(com.rexhub.createapparel.init.ModItems.SMART_PHONE.get())
                || com.simibubi.create.AllItems.SHOPPING_LIST.isIn(player.getMainHandItem())) return;
        SmartPhoneItem.edit(event, citizen);
    }
}
