package com.rexhub.createapparel.item;

import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.menu.CitizenMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraftforge.network.NetworkHooks;

import com.rexhub.createapparel.citizen.CitizenConversion;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;


public final class SmartPhoneItem extends Item {
    public SmartPhoneItem(Properties properties) { super(properties); }

    public void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity().getItemInHand(event.getHand()).getItem() instanceof SmartPhoneItem)) return;
        if (event.getTarget() instanceof Citizen citizen) {
            edit(event, citizen);
            return;
        }
        if (!(event.getTarget() instanceof Villager villager)
                || villager.getType() != net.minecraft.world.entity.EntityType.VILLAGER) return;
        event.setCanceled(true);
        if (event.getLevel().isClientSide) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        var result = CitizenConversion.convert(villager);
        event.setCancellationResult(result == CitizenConversion.Result.SUCCESS ? InteractionResult.CONSUME : InteractionResult.FAIL);
        if (result == CitizenConversion.Result.FAILED) {
            event.getEntity().displayClientMessage(Component.translatable("message.createapparel.citizen_conversion_failed"), true);
        }
    }

    public static void edit(PlayerInteractEvent event, Citizen citizen) {
            event.setCanceled(true);
            if (event.getEntity().level().isClientSide) {
                event.setCancellationResult(InteractionResult.SUCCESS);
            } else if (event.getEntity() instanceof ServerPlayer player && CitizenMenu.canEdit(player, citizen)
                    && citizen.interaction().canBegin(player)) {
                com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.get(player.serverLevel())
                        .forceActive(citizen, com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.Reason.INTERACTION, 100);
                NetworkHooks.openScreen(player,
                        new SimpleMenuProvider((id, inventory, viewer) -> new CitizenMenu(id, inventory, citizen),
                                Component.translatable("container.createapparel.citizen")),
                        buffer -> buffer.writeVarInt(citizen.getId()));
                event.setCancellationResult(InteractionResult.CONSUME);
            } else event.setCancellationResult(InteractionResult.FAIL);
    }
}
