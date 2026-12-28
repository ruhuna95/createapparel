package com.rexhub.createapparel.production;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;

@Mod(ProductionProbe.ID)
public final class ProductionProbe {
    public static final String ID = "apparel_production_probe";
    static final Path ROOT = Path.of(System.getProperty("apparel.production.results"));
    private static int ticks;
    private static boolean armed, done;

    public ProductionProbe() { }

    static void mark(String name) throws Exception { Files.writeString(ROOT.resolve(name), "passed"); }
    static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    @net.neoforged.fml.common.EventBusSubscriber(modid = ID)
    public static final class ServerChecks {
        @SubscribeEvent
        public static void tick(ServerTickEvent.Post event) {
            if (done) return;
            try {
                var server = event.getServer();
                var player = server.getPlayerList().getPlayerByName("ApparelQA");
                if (player == null) return;
                if (!armed) {
                    player.getInventory().selected = 0;
                    player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(com.rexhub.createapparel.init.ModItems.SMART_PHONE.get()));
                    var reference = new com.rexhub.createapparel.fashion.PurchasedRegisterRef(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), 0,
                            player.level().dimension().location(), player.blockPosition());
                    com.rexhub.createapparel.fashion.RetailLinkSession.start(player, net.minecraft.world.InteractionHand.MAIN_HAND, reference);
                    require(reference.equals(com.rexhub.createapparel.fashion.RetailLinkSession.selected(player)), "Retail session was not armed");
                    player.connection.handleSetCarriedItem(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(1));
                    player.connection.handleSetCarriedItem(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(0));
                    require(!player.getPersistentData().contains("ApparelShopLink"), "Retail Mixin failed before any player tick");
                    com.rexhub.createapparel.fashion.RetailLinkSession.start(player, net.minecraft.world.InteractionHand.MAIN_HAND, reference);
                    var manual = net.minecraft.world.item.crafting.CraftingInput.of(1, 1,
                            java.util.List.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER)));
                    require(manual instanceof com.rexhub.createapparel.photo.ManualCraftingInput, "CraftingInput Mixin not applied");
                    var input = (com.rexhub.createapparel.photo.ManualCraftingInput) manual;
                    input.createapparel$setManual(true);
                    require(input.createapparel$isManual(), "Manual crafting input flag lost");
                    armed = true;
                    mark("server-armed");
                }
                if (!Files.exists(ROOT.resolve("client-packet-sent")) || ++ticks < 40) return;
                require(player.getInventory().selected == 0, "Carried slot packet round trip incomplete");
                require(!player.getPersistentData().contains("ApparelShopLink"), "RetailCarriedSlotMixin did not clear link on real packets");
                done = true;
                mark("server-passed");
                LogUtils.getLogger().info("PRODUCTION_SERVER_PROBE_PASSED");
            } catch (Throwable failure) {
                done = true;
                LogUtils.getLogger().error("PRODUCTION_PROBE_FAILED", failure);
                try { mark("failed"); } catch (Exception e) { failure.addSuppressed(e); }
            }
        }
    }
}
