package com.rexhub.createapparel.item;

import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.menu.CitizenMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;

import com.rexhub.createapparel.citizen.CitizenConversion;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;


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
        var result = editCitizen(event, citizen);
        if (event instanceof PlayerInteractEvent.EntityInteract interact) {
            interact.setCanceled(true);
            interact.setCancellationResult(result);
        } else if (event instanceof PlayerInteractEvent.EntityInteractSpecific specific) {
            specific.setCanceled(true);
            specific.setCancellationResult(result);
        }
    }

    private static InteractionResult editCitizen(PlayerInteractEvent event, Citizen citizen) {
        if (event.getEntity().level().isClientSide) {
            return InteractionResult.SUCCESS;
        } else if (event.getEntity() instanceof ServerPlayer player && CitizenMenu.canEdit(player, citizen)
                && citizen.interaction().canBegin(player)) {
            com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.get(player.serverLevel())
                    .forceActive(citizen, com.rexhub.createapparel.citizen.route.CitizenActivityScheduler.Reason.INTERACTION, 100);
            player.openMenu(
                    new SimpleMenuProvider((id, inventory, viewer) -> new CitizenMenu(id, inventory, citizen),
                            Component.translatable("container.createapparel.citizen")),
                    buffer -> buffer.writeVarInt(citizen.getId()));
            return InteractionResult.CONSUME;
        } else return InteractionResult.FAIL;
    }
}
