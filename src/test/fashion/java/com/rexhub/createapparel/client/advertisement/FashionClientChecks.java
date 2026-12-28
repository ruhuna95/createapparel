package com.rexhub.createapparel.client.advertisement;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.advertisement.*;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.init.ModEntities;
import com.rexhub.createapparel.photo.*;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import com.rexhub.createapparel.commerce.BagConfiguration;
import com.rexhub.createapparel.commerce.BagSettings;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.rexhub.createapparel.commerce.ShoppingVisual;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import java.nio.file.Path;
import java.util.Objects;

@net.neoforged.fml.common.EventBusSubscriber(modid = CreateApparel.MOD_ID, value = Dist.CLIENT)
public final class FashionClientChecks {
    private static int stage, ticks, total;
    private static volatile AdvertisingPhotoData photo;
    private static volatile Throwable failure;
    private static volatile int menuCitizenId;
    private static volatile com.rexhub.createapparel.commerce.ShopInteraction.Open shop;
    private static long generation;
    private static java.util.concurrent.CompletableFuture<Void> reload;
    private static int cameraStep;
    private static int cameraFrames;
    private static boolean heardTrade;
    private static net.minecraft.world.item.ItemStack cameraOutfit = net.minecraft.world.item.ItemStack.EMPTY;
    private static final BlockPos BAG_TEST_POS = new BlockPos(0, -60, 42);
    private static volatile boolean bagSaved;
    private static volatile boolean cameraOwnedPreserved;
    private static volatile boolean cameraStylesResent;
    private static String world;

    private FashionClientChecks() { }
    @SubscribeEvent public static void photoFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if ((stage == 121 || stage == 125) && Minecraft.getInstance().getOverlay() == null) {
            try {
                if (stage == 121) {
                    if (PhotoBatchChecks.frame()) stage = 122;
                } else if (PhotoBatchChecks.rejoined()) {
                    LogUtils.getLogger().info("FASHION_CLIENT_QA_SUCCESS photo batch");
                    stage = 99;
                    Minecraft.getInstance().stop();
                }
            } catch (Throwable throwable) {
                failure = throwable;
            }
            return;
        }
    }
    @SubscribeEvent public static void photoStart(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre event) {
        if (stage != 6 || reload == null || !reload.isDone()
                || Minecraft.getInstance().getOverlay() != null || PhotoLifetimeChecks.done()) return;
        try {
            PhotoLifetimeChecks.frame(photo);
        } catch (Throwable throwable) {
            failure = throwable;
        }
    }
    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("apparel.fashionTest.client") || stage == 99) return;
        var mc = Minecraft.getInstance(); if (mc.getOverlay() != null) return;
        try {
            if (failure != null) throw new AssertionError("Fashion server fixture failed", failure);
            if (++total > 2400) throw new AssertionError("Fashion client timed out at stage " + stage);
            if (stage == 0 && mc.screen != null) {
                stage = 1; mc.options.pauseOnLostFocus = false; mc.options.renderDistance().set(6); mc.options.simulationDistance().set(6); mc.options.guiScale().set(2);
                org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720); mc.resizeDisplay();
                world = "fashion-qa-" + System.nanoTime();
                mc.createWorldOpenFlows().createFreshLevel(world,
                        new net.minecraft.world.level.LevelSettings("Fashion QA", net.minecraft.world.level.GameType.CREATIVE, false, net.minecraft.world.Difficulty.PEACEFUL,
                                false, new net.minecraft.world.level.GameRules(), net.minecraft.world.level.WorldDataConfiguration.DEFAULT), new WorldOptions(23, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); return;
            }
            if (stage == 122) {
                stage = 123;
                mc.level.disconnect();
                mc.disconnect(new net.minecraft.client.gui.screens.TitleScreen());
                return;
            }
            if (stage == 123 && mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen title) {
                stage = 124;
                ticks = 0;
                mc.createWorldOpenFlows().openWorld(world, () -> mc.setScreen(title));
                return;
            }
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            if (!System.getProperty("apparel.photoSkin", "").isBlank()) {
                if (stage == 1) {
                    mc.setScreen(null);
                    stage = 140;
                } else if (stage == 140 && OfflineSkinChecks.ready(mc, "initial")) {
                    reload = mc.reloadResourcePacks();
                    stage = 141;
                } else if (stage == 141 && reload.isDone() && OfflineSkinChecks.ready(mc, "reload")) {
                    stage = 122;
                } else if (stage == 124 && OfflineSkinChecks.ready(mc, "reconnect")) {
                    LogUtils.getLogger().info("FASHION_CLIENT_QA_SUCCESS offline skin");
                    stage = 99;
                    mc.stop();
                }
                return;
            }
            if (Boolean.getBoolean("apparel.chunkChecks")) {
                if (stage == 1) {
                    mc.setScreen(null);
                    ChunkWorldChecks.prepare(mc);
                    stage = 130;
                } else if (stage == 130 && ChunkWorldChecks.ready(mc)) {
                    stage = 122;
                } else if (stage == 124 && ChunkWorldChecks.afterReconnect(mc)) {
                    LogUtils.getLogger().info("FASHION_CLIENT_QA_SUCCESS chunks");
                    stage = 99;
                    mc.stop();
                }
                return;
            }
            if (stage == 124 && ++ticks >= 20) stage = 125;
            if (stage >= 121) return;
            if (stage == 1) {
                if (!System.getProperty("apparel.photoBatch", "").isBlank()) {
                    stage = 121;
                    mc.setScreen(null);
                    mc.options.enableVsync().set(false);
                    mc.options.framerateLimit().set(260);
                    return;
                }
                stage = 2; mc.setScreen(null);
                mc.getSingleplayerServer().execute(() -> {
                    try {
                        var level = mc.getSingleplayerServer().overworld(); level.setDayTime(6000);
                        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                        var player = level.getServer().getPlayerList().getPlayers().get(0); player.connection.teleport(0.5, -58.5, -8, 0, 8);
                        player.getInventory().selected = 0; player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(PhotoRegistries.CAMERA.get()));
                        player.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(PhotoRegistries.ADVERTISING_PHOTO.get()));
                        player.getInventory().setItem(2, new net.minecraft.world.item.ItemStack(AdvertisementRegistries.POSTER_ITEM.get()));
                        player.getInventory().setItem(3, new net.minecraft.world.item.ItemStack(ShoppingBags.BAGGER_ITEM.get()));
                        level.setBlockAndUpdate(new BlockPos(-5, -60, -1), ShoppingBags.BAGGER.get().defaultBlockState());
                        level.setBlockAndUpdate(new BlockPos(-5, -60, -2), ShoppingBags.RE_BAGGER.get().defaultBlockState());
                        player.getInventory().setItem(4, new net.minecraft.world.item.ItemStack(AdvertisementRegistries.SIGNAGE_BROADCASTER_ITEM.get()));
                        level.setBlockAndUpdate(new BlockPos(-5, -60, 1), AdvertisementRegistries.SIGNAGE_BROADCASTER.get().defaultBlockState());
                        Citizen citizen = Objects.requireNonNull(ModEntities.CITIZEN.get().create(level)); citizen.setPos(0, -60, 1); citizen.setNoAi(true);
                        level.addFreshEntity(citizen); photo = PhotographyService.snapshot(citizen); citizen.discard();
                        for (int x = 0; x < 3; x++) for (int y = 0; y < 2; y++) {
                            var pos = new BlockPos(1 - x, -60 + y, 0); level.setBlockAndUpdate(pos, AdvertisementRegistries.BILLBOARD_PANEL.get().defaultBlockState());
                            var panel = (AdvertisementPanelBlockEntity) level.getBlockEntity(pos); panel.initialize(player, new net.minecraft.nbt.CompoundTag());
                            if (x == 0 && y == 0) panel.content(AdvertisementSnapshot.photo(photo)); PanelGroupManager.merge(level, panel);
                        }
                        var posterPos = new BlockPos(5, -60, 0); var posterState = AdvertisementRegistries.POSTER.get().defaultBlockState();
                        level.setBlockAndUpdate(posterPos.south(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                        level.setBlockAndUpdate(posterPos.south().above(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                        level.setBlockAndUpdate(posterPos, posterState); var posterItem = new net.minecraft.world.item.ItemStack(AdvertisementRegistries.POSTER_ITEM.get());
                        com.rexhub.createapparel.item.ItemData.update(posterItem, tagData -> tagData.put("Advertisement", AdvertisementSnapshot.photo(photo).save()));
                        player.getInventory().setItem(2, posterItem.copy());
                        var printedBillboard = new net.minecraft.world.item.ItemStack(AdvertisementRegistries.BILLBOARD_PANEL_ITEM.get());
                        com.rexhub.createapparel.item.ItemData.update(printedBillboard, tagData -> tagData.put("Advertisement", AdvertisementSnapshot.photo(photo).save()));
                        player.getInventory().setItem(6, printedBillboard);
                        posterState.getBlock().setPlacedBy(level, posterPos, posterState, player, posterItem);
                        for (int y = 0; y < 2; y++) {
                            var pos = new BlockPos(-3, -60 + y, 0); level.setBlockAndUpdate(pos, AdvertisementRegistries.SIGNAGE_PANEL.get().defaultBlockState());
                            var panel = (AdvertisementPanelBlockEntity) level.getBlockEntity(pos); panel.initialize(player, new net.minecraft.nbt.CompoundTag());
                            if (y == 0) panel.channel("qa_channel"); PanelGroupManager.merge(level, panel);
                        }
                        AdvertisementNetworkSavedData.get(level).publish(player, "qa_channel", AdvertisementSnapshot.photo(photo));
                    } catch (Throwable throwable) { failure = throwable; }
                }); return;
            }
            if (photo == null || ++ticks < (stage == 113 ? 2 : 40)) return;
            if (!AdvertisementIconGenerator.generate()) return;
            if (stage == 2) {
                for (var bag : ShoppingBags.ITEMS) {
                    var model = com.simibubi.create.AllPartialModels.PACKAGES.get(bag.getId());
                    var rigging = com.simibubi.create.AllPartialModels.PACKAGE_RIGGING.get(bag.getId());
                    var missing = mc.getModelManager().getMissingModel();
                    if (model == null || rigging == null || model.get() == missing || rigging.get() == missing
                            || mc.getItemRenderer().getModel(bag.get().getDefaultInstance(), mc.level, mc.player, 0) == missing)
                        throw new AssertionError("Missing bag model or rigging " + bag.getId());
                }
                for (int slot = 0; slot < 5; slot++) {
                    var stack = mc.player.getInventory().getItem(slot);
                    if (stack.isEmpty() || mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0) == mc.getModelManager().getMissingModel()) {
                        throw new AssertionError("Fashion item model missing in slot " + slot);
                    }
                }
                if (!mc.player.getInventory().getItem(2).hasFoil() || !mc.player.getInventory().getItem(6).hasFoil()
                        || new net.minecraft.world.item.ItemStack(AdvertisementRegistries.POSTER_ITEM.get()).hasFoil())
                    throw new AssertionError("Printed poster and billboard items must glint while blank media remain plain");
                if (!capture(photo, 2, 1, "fashion-photo-landscape.png")) return;
                stage = 3; ticks = 0; return;
            }
            if (stage == 3) {
                if (!capture(photo, 1, 3, "fashion-photo-portrait.png")) return;
                stage = 4; ticks = 0; return;
            }
            if (stage == 4) {
                if (!(mc.level.getBlockEntity(new BlockPos(-3, -60, 0)) instanceof AdvertisementPanelBlockEntity signage)
                        || ClientAdvertisementChannels.snapshot(signage).photo() == null) return;
                var poster = (AdvertisementPanelBlockEntity) mc.level.getBlockEntity(new BlockPos(5, -60, 0));
                if (poster == null || poster.width() != 1 || poster.height() != 2 || poster.localSnapshot().photo() == null)
                    throw new AssertionError("The world poster must be a vertical printed 1 by 2 surface");
                var backing = mc.getBlockRenderer().getBlockModel(poster.getBlockState()).getParticleIcon(net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
                if (!backing.contents().name().equals(net.minecraft.resources.ResourceLocation.parse("minecraft:painting/back")))
                    throw new AssertionError("The painting backing must be stitched into the block atlas");
                screenshot("fashion-world.png"); stage = 5; ticks = 0;
                mc.getSingleplayerServer().execute(() -> {
                    try {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                        var citizen = Objects.requireNonNull(ModEntities.CITIZEN.get().create(player.serverLevel()));
                        citizen.setPos(0.5, -60, -6); citizen.setNoAi(true); player.serverLevel().addFreshEntity(citizen);
                        citizen.citizenState().loadout().setStackInSlot(com.rexhub.createapparel.garment.GarmentSlot.TOP.ordinal(),
                                new net.minecraft.world.item.ItemStack(com.rexhub.createapparel.init.ModItems.SHIRT_LONGSLEEVES.get()));
                        var outfit = citizen.citizenState().loadout();
                        if (!outfit.setStyle(com.rexhub.createapparel.garment.GarmentSlot.TOP, "tuck", "tucked")
                                || !outfit.setStyle(com.rexhub.createapparel.garment.GarmentSlot.TOP, "sleeves", "rolled")
                                || !outfit.setStyle(com.rexhub.createapparel.garment.GarmentSlot.TOP, "open", "opened"))
                            throw new AssertionError("The camera model must start with non-default clothing styles");
                        menuCitizenId = citizen.getId();
                        player.getInventory().setItem(9, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 64));
                        var trial = new net.minecraft.world.item.ItemStack(com.rexhub.createapparel.init.ModItems.T_SHIRT.get());
                        com.rexhub.createapparel.item.ItemData.update(trial, tagData -> tagData.putBoolean("CameraTrial", true)); player.getInventory().setItem(10, trial);
                        PhotographyService.open(player, citizen, net.minecraft.world.InteractionHand.MAIN_HAND);
                    } catch (Throwable throwable) { failure = throwable; }
                }); return;
            }
            if (stage == 5) {
                if (!(mc.screen instanceof PhotographyScreen screen) || !checkCamera(mc, screen)) return;
                screenshot("fashion-photography-gui.png"); generation = com.rexhub.createapparel.client.garment.ClientGarmentAssets.INSTANCE.generation();
                PhotoLifetimeChecks.remember();
                mc.player.closeContainer(); reload = mc.reloadResourcePacks(); stage = 6; ticks = 0; return;
            }
            if (stage == 6) {
                if (!reload.isDone()) return; reload.join();
                if (!PhotoLifetimeChecks.done()) return;
                var returned = mc.player.getInventory().getItem(10);
                if (!returned.is(com.rexhub.createapparel.init.ModItems.T_SHIRT.get()) || !com.rexhub.createapparel.item.ItemData.hasData(returned) || !com.rexhub.createapparel.item.ItemData.read(returned).getBoolean("CameraTrial"))
                    throw new AssertionError("Closing did not synchronize the original owned clothing");
                if (com.rexhub.createapparel.client.garment.ClientGarmentAssets.INSTANCE.generation() <= generation) throw new AssertionError("Resource generation did not advance");
                if (!capture(photo, 4, 2, "fashion-photo-after-reload.png")) return;
                mc.getSingleplayerServer().execute(() -> {
                    try {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                        AdvertisementNetworkSavedData.get(player.serverLevel()).publish(player, "qa_channel", AdvertisementSnapshot.DEFAULT);
                    } catch (Throwable throwable) { failure = throwable; }
                }); stage = 7; ticks = 0; return;
            }
            if (stage == 7) {
                if (!(mc.level.getBlockEntity(new BlockPos(-3, -60, 0)) instanceof AdvertisementPanelBlockEntity signage)
                        || ClientAdvertisementChannels.snapshot(signage).photo() != null) return;
                var billboard = (AdvertisementPanelBlockEntity) mc.level.getBlockEntity(new BlockPos(1, -60, 0));
                if (billboard.localSnapshot().photo() == null) throw new AssertionError("Channel update changed a static advertisement");
                var playerPhoto = new AdvertisingPhotoData(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), mc.player.getUUID(), photo.appearance(), photo.age(),
                        photo.garments(), photo.pose(), photo.layout());
                if (!capture(playerPhoto, 2, 1, "fashion-player-photo.png")) return;
                mc.getSingleplayerServer().execute(() -> {
                    try {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                        var layout = photo.layout();
                        var fixed = photo.withLayout(new PhotoLayout(layout.background(), layout.framing(), layout.aspect(), layout.horizontal(), layout.vertical(), layout.mirror(), 75));
                        var item = new net.minecraft.world.item.ItemStack(PhotoRegistries.ADVERTISING_PHOTO.get()); fixed.write(item);
                        player.getInventory().setItem(1, item); PhotographyMenu.openEdit(player, fixed, 1);
                    } catch (Throwable throwable) { failure = throwable; }
                }); stage = 70; ticks = 0; return;
            }
            if (stage == 70) {
                if (!(mc.screen instanceof PhotoEditScreen screen) || screen.getMenu().mode() != PhotographyMenu.Mode.EDIT) return;
                if (net.neoforged.fml.ModList.get().isLoaded("jei")) com.rexhub.createapparel.compat.jei.FashionJeiChecks.checkHidden(screen);
                var buttons = screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                        .map(net.minecraft.client.gui.components.Button.class::cast).toList();
                if (buttons.size() != 7 || !screen.getMenu().slots.isEmpty()
                        || buttons.stream().anyMatch(button -> button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents content
                        && content.getKey().equals("screen.createapparel.photo.body_yaw")))
                    throw new AssertionError("Photo editing must not offer pose or body direction settings");
                mc.gameMode.handleInventoryButtonClick(screen.getMenu().containerId, 7);
                mc.gameMode.handleInventoryButtonClick(screen.getMenu().containerId, 1);
                stage = 71; ticks = 0; return;
            }
            if (stage == 71) {
                if (!(mc.screen instanceof PhotoEditScreen screen) || screen.getMenu().preview().layout().framing() != PhotoLayout.Framing.UPPER_BODY || ticks < 44) return;
                if (screen.getMenu().preview().layout().bodyYaw() != 75) throw new AssertionError("Editing changed the captured body direction");
                screenshot("fashion-photo-edit-fixed-direction.png");
                mc.gameMode.handleInventoryButtonClick(screen.getMenu().containerId, 8);
                stage = 72; ticks = 0; return;
            }
            if (stage == 72) {
                if (mc.screen != null) return;
                mc.getSingleplayerServer().execute(() -> {
                    try {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                        var edited = AdvertisingPhotoData.read(player.getInventory().getItem(1));
                        if (edited == null || edited.layout().bodyYaw() != 75 || edited.layout().framing() != PhotoLayout.Framing.UPPER_BODY)
                            throw new AssertionError("Saved edits must retain captured rotation while allowing framing changes");
                        var citizen = (Citizen) player.serverLevel().getEntity(menuCitizenId);
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                                new net.minecraft.world.item.ItemStack(com.rexhub.createapparel.init.ModItems.SMART_PHONE.get()));
                        var interactionEvent = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(player,
                                net.minecraft.world.InteractionHand.MAIN_HAND, citizen);
                        ((com.rexhub.createapparel.item.SmartPhoneItem) com.rexhub.createapparel.init.ModItems.SMART_PHONE.get()).interact(interactionEvent);
                    } catch (Throwable throwable) { failure = throwable; }
                }); stage = 8; ticks = 0; return;
            }
            if (stage == 8) {
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.CitizenScreen screen)) return;
                var button = lockButton(screen);
                int left = (mc.getWindow().getGuiScaledWidth() - 300) / 2;
                int top = (mc.getWindow().getGuiScaledHeight() - 228) / 2;
                if (button.getWidth() != 18 || button.getHeight() != 18 || button.getX() != left + 76 || button.getY() != top + 36
                        || button.getTooltip() == null) throw new AssertionError("Outfit lock button bounds or tooltip are incorrect");
                screenshot("fashion-outfit-unlocked.png");
                button.onPress(); stage = 9; ticks = 0; return;
            }
            if (stage == 9) {
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.CitizenScreen screen)
                        || !screen.getMenu().citizen().citizenState().fashion().forceFashion()) return;
                screenshot("fashion-outfit-locked.png");
                stage = 120;
                ticks = 0;
                mc.getSingleplayerServer().execute(() -> {
                    try { spawnShoppers(mc.getSingleplayerServer().overworld()); }
                    catch (Throwable throwable) { failure = throwable; }
                });
                return;
            }
            if (stage == 120) {
                if (!shoppersRendered) return;
                screenshot("commerce-citizen-shopping.png");
                mc.getSingleplayerServer().execute(() -> {
                    for (int id : shoppers) {
                        var shopper = mc.getSingleplayerServer().overworld().getEntity(id);
                        if (shopper != null) shopper.discard();
                    }
                });
                mc.player.closeContainer();
                AdvertisementSceneClientChecks.start(mc); stage = 95; ticks = 0; return;
            }
            if (stage == 95 && AdvertisementSceneClientChecks.tick(mc)) {
                com.rexhub.createapparel.client.screen.BagScreen.open(new com.rexhub.createapparel.commerce.BagConfiguration.Open(
                        new BlockPos(-5, -60, -1), new BagSettings(1, 11, BagSettings.RANDOM_RARE)));
                stage = 96;
                ticks = 0;
                return;
            }
            if (stage == 96) {
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.BagScreen)) throw new AssertionError("Bagger controls");
                screenshot("commerce-bagger.png");
                var buttons = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                var palette = buttons.get(3);
                palette.onPress();
                stage = 90;
                ticks = 0;
                return;
            }
            if (stage == 90) {
                screenshot("commerce-palette.png");
                var screen = Objects.requireNonNull(mc.screen);
                screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                var buttons = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                var palette = buttons.get(3);
                for (int i : new int[]{0, 3, 2}) {
                    var control = buttons.get(i);
                    if (!screen.mouseScrolled(control.getX() + 2, control.getY() + 2, 0, -1)) throw new AssertionError("Bag scroll " + i);
                }
                if (palette.active || screen.mouseScrolled(palette.getX() + 2, palette.getY() + 2, 0, -1))
                    throw new AssertionError("Random color must disable the palette");
                stage = 91;
                ticks = 0;
                return;
            }
            if (stage == 91) {
                screenshot("commerce-random.png");
                var screen = Objects.requireNonNull(mc.screen);
                var design = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(1);
                if (!screen.mouseScrolled(design.getX() + 2, design.getY() + 2, 0, -1)
                        || !design.getMessage().getString().contains("Creeper")) throw new AssertionError("Rare design scroll");
                stage = 92;
                ticks = 0;
                return;
            }
            if (stage == 92) {
                screenshot("commerce-design.png");
                var controls = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                String preset = net.minecraft.client.resources.language.I18n.get("screen.createapparel.bag_by_design");
                for (int i : new int[]{0, 2}) {
                    var button = controls.get(i);
                    if (button.active || !button.getMessage().getString().contains(preset))
                        throw new AssertionError("Fixed design must replace the previous size and color labels");
                }
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    try { shop = CommerceClientFixture.create(server.overworld()); }
                    catch (Throwable error) { failure = error; }
                });
                stage = 97;
                ticks = 0;
                return;
            }
            if (stage == 97 && shop != null) {
                com.rexhub.createapparel.client.screen.ShopScreen.open(shop);
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.ShopScreen)) return;
                stage = 98;
                ticks = 0;
                return;
            }
            if (stage == 98) {
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.ShopScreen)) throw new AssertionError("Shop closed");
                screenshot("commerce-mannequin.png");
                com.rexhub.createapparel.client.screen.ShopPreviewChecks.checkFaceCenters();
                stage = 93;
                ticks = 0;
                return;
            }
            if (stage == 93) {
                screenshot("commerce-price.png");
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.ShopScreen screen)
                        || !screen.mouseClicked(screen.width / 2 - 48, screen.height / 2 - 14, 1))
                    throw new AssertionError("Missing price hit target");
                stage = 94;
                ticks = 0;
                return;
            }
            if (stage == 94) {
                if (!(mc.screen instanceof com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen board))
                    throw new AssertionError("Long press did not open Create amount board");
                screenshot("commerce-price-amount.png");
                board.onClose();
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.ShopScreen))
                    throw new AssertionError("Amount board lost shop");
                mc.setScreen(null);
                mc.options.hideGui = true;
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    try { CommerceClientFixture.showcase(server.overworld()); }
                    catch (Throwable error) { failure = error; }
                });
                stage = 100;
                ticks = 0;
                return;
            }
            if (stage == 100) {
                screenshot("commerce-machines.png");
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayers().get(0);
                    player.connection.teleport(2.8, -60, 18.4, 41, 8);
                    player.getInventory().setItem(0, ShoppingBags.ITEMS.get(27).get().getDefaultInstance());
                });
                mc.options.hideGui = false;
                stage = 101;
                ticks = 0;
                return;
            }
            if (stage == 101) {
                screenshot("commerce-bags.png");
                mc.getToasts().clear();
                mc.setScreen(CommerceClientFixture.catalog());
                stage = 102;
                ticks = 0;
                return;
            }
            if (stage == 102) {
                screenshot("commerce-catalog.png");
                mc.setScreen(null);
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayers().get(0);
                    player.connection.teleport(0.5, -60, 40, 0, -22);
                    player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ShoppingBags.ITEMS.get(62).get().getDefaultInstance());
                });
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                stage = 103;
                ticks = 0;
                return;
            }
            if (stage == 103) {
                if (ticks == 40) screenshot("commerce-gravity.png");
                if (!BagMotionChecks.tick(mc, ticks - 40)) return;
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                mc.options.hideGui = true;
                showPonder(mc, ShoppingBags.BAGGER_ITEM.get(), 176);
                stage = 104;
                ticks = 0;
                return;
            }
            if (stage == 104) {
                screenshot("commerce-ponder-bagger.png");
                showPonder(mc, ShoppingBags.RE_BAGGER_ITEM.get(), 402);
                stage = 105;
                ticks = 0;
                return;
            }
            if (stage == 105) {
                screenshot("commerce-ponder-rebagger.png");
                showPonder(mc, com.rexhub.createapparel.init.ModItems.CLOTHING_RACK.get(), 377);
                stage = 106;
                ticks = 0;
                return;
            }
            if (stage == 106) {
                screenshot("commerce-ponder-shop.png");
                mc.options.hideGui = false;
                mc.setScreen(null);
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayers().get(0);
                    player.getInventory().setItem(0, com.rexhub.createapparel.init.ModItems.SMART_PHONE.get().getDefaultInstance());
                    server.overworld().setBlockAndUpdate(BAG_TEST_POS, ShoppingBags.RE_BAGGER.get().defaultBlockState());
                    com.rexhub.createapparel.network.ModNetwork.openBags(player,
                            new BagConfiguration.Open(BAG_TEST_POS, new BagSettings(2, 4, BagSettings.FIRST_DESIGN + 8)));
                });
                stage = 107;
                ticks = 0;
                return;
            }
            if (stage == 107) {
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.BagScreen screen))
                    throw new AssertionError("Missing Re-Bagger screen");
                screenshot("commerce-rebagger.png");
                var buttons = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                var design = buttons.get(1);
                if (!design.getMessage().getString().contains("Up")) throw new AssertionError("Server design did not reach GUI");
                screen.mouseScrolled(design.getX() + 1, design.getY() + 1, 0, -1);
                buttons.get(4).onPress();
                stage = 108;
                ticks = 0;
                return;
            }
            if (stage == 108) {
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    var machine = server.overworld().getBlockEntity(BAG_TEST_POS);
                    if (machine instanceof ShoppingBags.ReBagger &&
                            BagSettings.load(machine.getPersistentData()).equals(new BagSettings(2, 4, BagSettings.FIRST_DESIGN + 9))) {
                        bagSaved = true;
                    } else failure = new AssertionError("Selected design was not saved on Re-Bagger");
                });
                stage = 109;
                return;
            }
            if (stage == 109 && bagSaved) {
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    try { CommerceClientFixture.mirror(server.overworld()); }
                    catch (Throwable error) { failure = error; }
                });
                mc.options.hideGui = true;
                stage = 110;
                ticks = 0;
                return;
            }
            if (stage == 110) {
                screenshot("commerce-mirror.png");
                if (net.neoforged.fml.ModList.get().isLoaded("iris")) {
                    boolean active = com.rexhub.createapparel.client.compat.IrisCompat.shadersActive();
                    var view = com.rexhub.createapparel.client.mirror.MirrorRenderManager.INSTANCE.reflectionViewKey();
                    var textures = view.getClass().getDeclaredField("textures");
                    textures.setAccessible(true);
                    int targets = ((java.util.Map<?, ?>) textures.get(view)).size();
                    if (active != (targets == 0)) throw new AssertionError("Unexpected mirror targets " + targets);
                    com.mojang.logging.LogUtils.getLogger().info("IRIS_MIRROR_OK shaders={} targets={}", active, targets);
                }
                mc.options.hideGui = false;
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    try { CommerceClientFixture.rack(server.overworld()); }
                    catch (Throwable error) { failure = error; }
                });
                stage = 111;
                ticks = 0;
                return;
            }
            if (stage == 111) {
                screenshot("commerce-rack.png");
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> server.getPlayerList().getPlayers().get(0).connection.teleport(8.5, -60, 40, 0, 10.5F));
                stage = 112;
                ticks = 0;
                return;
            }
            if (stage == 112) {
                if (ticks == 40) {
                    screenshot("commerce-rack-price.png");
                    var pos = new net.minecraft.core.BlockPos(8, -60, 43);
                    var rack = (com.rexhub.createapparel.block.entity.ClothingRackBlockEntity) mc.level.getBlockEntity(pos);
                    var offer = rack.display().offers(mc.level.registryAccess(), pos).stream().findFirst().orElseThrow();
                    com.rexhub.createapparel.client.screen.ShopScreen.open(
                            new com.rexhub.createapparel.commerce.ShopInteraction.Open(offer.source().save(), true, true));
                    return;
                }
                if (ticks < 56) return;
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.ShopScreen))
                    throw new AssertionError("Rack menu closed");
                screenshot("commerce-rack-screen.png");
                mc.setScreen(null);
                mc.player.setYRot(15);
                mc.player.yRotO = 15;
                stage = 113;
                ticks = 0;
                return;
            }
            if (stage == 113) {
                screenshot("commerce-rack-clear.png");
                var server = Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(() -> {
                    try {
                        var player = server.getPlayerList().getPlayers().get(0);
                        player.connection.teleport(16.5, -60, 40, -90, 12);
                        CommerceClientFixture.create(server.overworld());
                    } catch (Throwable error) { failure = error; }
                });
                stage = 114;
                ticks = 0;
                return;
            }
            if (stage == 114 || stage >= 116 && stage <= 119) {
                if (!(mc.hitResult instanceof com.rexhub.createapparel.entity.MannequinPicking.PartHit hit)
                        || !(hit.getEntity() instanceof com.rexhub.createapparel.entity.Mannequin model))
                    throw new AssertionError("Sales mannequin not targeted at stage " + stage);
                var slot = com.rexhub.createapparel.entity.MannequinInteraction.clickedSlot(model.variant(), hit.part(),
                        model.mannequinState().loadout());
                String name = slot.map(Enum::name).orElse("NONE");
                String expected = switch (stage) {
                    case 114 -> "TOP";
                    case 116 -> "FACE";
                    case 117 -> "BOTTOM";
                    case 118 -> "FEET";
                    default -> "NONE";
                };
                if (!expected.equals(name)) throw new AssertionError("Expected " + expected + " at stage " + stage + ", got " + name);
                screenshot("commerce-mannequin-" + (stage == 114 ? "hover" : name.toLowerCase(java.util.Locale.ROOT)) + ".png");
                if (stage != 119) {
                    float pitch = switch (stage) {
                        case 114 -> -3;
                        case 116 -> 31;
                        case 117 -> 39;
                        default -> 43.6F;
                    };
                    mc.player.setXRot(pitch);
                    mc.player.xRotO = pitch;
                    stage = stage == 114 ? 116 : stage + 1;
                    ticks = 0;
                    return;
                }
                Objects.requireNonNull(mc.gameMode).interactAt(mc.player, model, hit, net.minecraft.world.InteractionHand.MAIN_HAND);
                stage = 115;
                ticks = 0;
                return;
            }
            if (stage == 115) {
                if (!(mc.screen instanceof com.rexhub.createapparel.client.screen.ShopScreen)
                        || !mc.player.getMainHandItem().isEmpty())
                    throw new AssertionError("Mannequin should open the shop without issuing a receipt");
                LogUtils.getLogger().info("FASHION_CLIENT_QA_SUCCESS"); stage = 99; mc.stop();
            }
        } catch (Throwable throwable) { stage = 99; LogUtils.getLogger().error("FASHION_CLIENT_QA_FAILED", throwable); mc.stop(); }
    }
    @SubscribeEvent public static void renderShopHover(net.neoforged.neoforge.client.event.ScreenEvent.Render.Pre event) {
        if (!Boolean.getBoolean("apparel.fashionTest.client") || (stage != 98 && stage != 93 && stage != 94)
                || !(event.getScreen() instanceof com.rexhub.createapparel.client.screen.ShopScreen screen)) return;
        event.setCanceled(true);
        int offset = stage == 98 ? 24 : 54;
        screen.renderWithTooltip(event.getGuiGraphics(), screen.width / 2 - 102 + offset,
                screen.height / 2 - 68 + offset, event.getPartialTick());
    }
    @SubscribeEvent public static void renderLockHover(net.neoforged.neoforge.client.event.ScreenEvent.Render.Pre event) {
        if (!Boolean.getBoolean("apparel.fashionTest.client") || stage != 9
                || !(event.getScreen() instanceof com.rexhub.createapparel.client.screen.CitizenScreen screen)) return;
        var button = lockButton(screen);
        event.setCanceled(true);
        screen.renderWithTooltip(event.getGuiGraphics(), button.getX() + 9, button.getY() + 9, event.getPartialTick());
    }
    private static net.minecraft.client.gui.components.Button lockButton(com.rexhub.createapparel.client.screen.CitizenScreen screen) {
        return screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                .map(net.minecraft.client.gui.components.Button.class::cast)
                .filter(button -> button.getMessage().equals(net.minecraft.network.chat.Component.translatable("screen.createapparel.fashion.lock")))
                .findFirst().orElseThrow(() -> new AssertionError("Outfit lock icon button is missing"));
    }
    static boolean capture(AdvertisingPhotoData data, int width, int height, String filename) throws java.io.IOException {
        var image = PhotoRenderCache.image(data, width, height); if (image == null) return false;
        if (!PhotoRenderCache.image(data, width, height).texture().equals(image.texture())) throw new AssertionError("Equivalent images do not share cache");
        int before = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
        var texture = Minecraft.getInstance().getTextureManager().getTexture(image.texture());
        try (var pixels = new com.mojang.blaze3d.platform.NativeImage(image.width(), image.height(), true)) {
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(texture.getId()); pixels.downloadTexture(0, false);
            java.util.Set<Integer> colors = new java.util.HashSet<>();
            for (int x = 0; x < image.width(); x += 4) for (int y = 0; y < image.height(); y += 4) colors.add(pixels.getPixelRGBA(x, y));
            if (colors.size() < 5) throw new AssertionError("Photo render is blank: " + filename);
            pixels.flipY(); pixels.writeToFile(output(filename));
        } finally { com.mojang.blaze3d.platform.GlStateManager._bindTexture(before); }
        return true;
    }
    @SubscribeEvent public static void sound(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
        if (Boolean.getBoolean("apparel.fashionTest.client") && event.getSound() != null
                && event.getSound().getLocation().equals(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP.getLocation())) heardTrade = true;
    }
    private static boolean checkCamera(Minecraft mc, PhotographyScreen screen) throws java.io.IOException {
        var menu = screen.getMenu();
        int left = (mc.getWindow().getGuiScaledWidth() - PhotographyMenuLayout.WIDTH) / 2;
        int top = (mc.getWindow().getGuiScaledHeight() - PhotographyMenuLayout.HEIGHT) / 2;
        if (cameraStep == 0) {
            if (++cameraFrames < 8) return false;
            var initialStyles = menu.loadout().styleState(com.rexhub.createapparel.garment.GarmentSlot.TOP).styles();
            if (!"tucked".equals(initialStyles.get("tuck")) || !"rolled".equals(initialStyles.get("sleeves"))
                    || !"opened".equals(initialStyles.get("open")))
                throw new AssertionError("Initial slot synchronization lost the model's worn clothing styles");
            screenshot("fashion-camera-initial-worn-styles.png");
            if (net.neoforged.fml.ModList.get().isLoaded("jei"))
                com.rexhub.createapparel.compat.jei.FashionJeiChecks.checkCamera(screen);
            var buttons = screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast).toList();
            if (buttons.stream().filter(button -> button.getX() == left + PhotographyMenuLayout.SETTINGS_X).count() != 8
                    || buttons.stream().noneMatch(com.rexhub.createapparel.client.screen.ColorButton.class::isInstance))
                throw new AssertionError("Camera must have eight settings including the shared color selector, without capture/cancel buttons");
            if (menu.getSlot(PhotographyMenu.RESULT_SLOT).hasItem()) throw new AssertionError("Unpaid photo result is visible");
            if (menu.preview().layout().background() != com.rexhub.createapparel.material.FabricColor.WHITE)
                throw new AssertionError("New camera photos must default to white");
            for (var slot : com.rexhub.createapparel.garment.GarmentSlot.values()) {
                var position = com.rexhub.createapparel.menu.ApparelMenu.apparelSlotPosition(slot);
                if (menu.getSlot(slot.ordinal()).x != position.x() + PhotographyMenuLayout.GARMENT_X_OFFSET || menu.getSlot(slot.ordinal()).y != position.y())
                    throw new AssertionError("Camera clothing grid differs from Wardrobe");
            }
            if (net.minecraft.network.chat.Component.translatable("screen.createapparel.photo.return_clothes").getString()
                    .equals("screen.createapparel.photo.return_clothes")) throw new AssertionError("Clothing return notice is not localized");
            cameraOutfit = menu.getSlot(com.rexhub.createapparel.garment.GarmentSlot.TOP.ordinal()).getItem().copy();
            transferClothing(screen, com.rexhub.createapparel.garment.GarmentSlot.TOP.ordinal(), PhotographyMenu.INVENTORY_START + 2, left, top);
            cameraStep = 10; return false;
        }
        int topSlot = com.rexhub.createapparel.garment.GarmentSlot.TOP.ordinal();
        if (cameraStep == 10) {
            if (!menu.getCarried().isEmpty() || menu.getSlot(topSlot).hasItem()
                    || !net.minecraft.world.item.ItemStack.matches(menu.getSlot(PhotographyMenu.INVENTORY_START + 2).getItem(), cameraOutfit)) return false;
            transferClothing(screen, PhotographyMenu.INVENTORY_START + 1, topSlot, left, top);
            cameraStep = 11; cameraFrames = 0; return false;
        }
        if (cameraStep == 11) {
            var trial = menu.getSlot(topSlot).getItem();
            if (!menu.getCarried().isEmpty() || !com.rexhub.createapparel.item.ItemData.hasData(trial) || !com.rexhub.createapparel.item.ItemData.read(trial).getBoolean("CameraTrial") || ++cameraFrames < 4) return false;
            screenshot("fashion-camera-trial-clothes.png");
            transferClothing(screen, topSlot, PhotographyMenu.INVENTORY_START + 1, left, top);
            cameraStep = 12; return false;
        }
        if (cameraStep == 12) {
            if (!menu.getCarried().isEmpty() || menu.getSlot(topSlot).hasItem()
                    || !menu.getSlot(PhotographyMenu.INVENTORY_START + 1).hasItem()) return false;
            transferClothing(screen, PhotographyMenu.INVENTORY_START + 2, topSlot, left, top);
            cameraStep = 13; return false;
        }
        if (cameraStep == 13) {
            if (!menu.getCarried().isEmpty() || !net.minecraft.world.item.ItemStack.matches(menu.getSlot(topSlot).getItem(), cameraOutfit)) return false;
            mc.getSingleplayerServer().execute(() -> {
                var actual = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).getInventory().getItem(10);
                if (!actual.is(com.rexhub.createapparel.init.ModItems.T_SHIRT.get()) || !com.rexhub.createapparel.item.ItemData.hasData(actual) || !com.rexhub.createapparel.item.ItemData.read(actual).getBoolean("CameraTrial"))
                    failure = new AssertionError("Trial operations modified the real owned clothing");
                cameraOwnedPreserved = true;
            });
            cameraStep = 14; return false;
        }
        if (cameraStep == 14) {
            if (!cameraOwnedPreserved) return false;
            transferClothing(screen, topSlot, PhotographyMenu.INVENTORY_START + 2, left, top);
            transferClothing(screen, PhotographyMenu.INVENTORY_START + 1, topSlot, left, top);
            cameraStep = 15; return false;
        }
        if (cameraStep == 15) {
            if (!menu.getSlot(topSlot).getItem().is(com.rexhub.createapparel.init.ModItems.T_SHIRT.get())) return false;
            var style = screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast)
                    .filter(button -> button.getX() == left + PhotographyMenuLayout.STYLE_X).findFirst();
            if (style.isEmpty()) return false;
            if (!style.get().active || style.get().getMessage().getString().contains("style.createapparel."))
                throw new AssertionError("Camera style selector is disabled or not localized");
            style.get().onPress();
            cameraStep = 16; return false;
        }
        if (cameraStep == 16) {
            if (!"tucked".equals(menu.loadout().styleState(com.rexhub.createapparel.garment.GarmentSlot.TOP).styles().get("tuck"))) return false;
            screenshot("fashion-camera-style-selector.png");
            screen.mouseScrolled(left + 40, top + 70, 0, -1);
            screen.mouseScrolled(left + 40, top + 70, 0, -1);
            screen.mouseScrolled(left + 40, top + 70, 0, 1);
            cameraStep = 17; return false;
        }
        if (cameraStep == 17) {
            if (menu.setting(7) == topSlot) return false;
            screen.mouseScrolled(left + 40, top + 70, 0, 1);
            cameraStep = 18; return false;
        }
        if (cameraStep == 18) {
            if (menu.setting(7) != topSlot) return false;
            screen.mouseScrolled(left + PhotographyMenuLayout.STYLE_X + 10, top + PhotographyMenuLayout.STYLE_Y + 9, 0, 1);
            cameraStep = 19; return false;
        }
        if (cameraStep == 19) {
            if (!"untucked".equals(menu.loadout().styleState(com.rexhub.createapparel.garment.GarmentSlot.TOP).styles().get("tuck"))) return false;
            screen.mouseScrolled(left + PhotographyMenuLayout.STYLE_X + 10, top + PhotographyMenuLayout.STYLE_Y + 9, 0, -1);
            cameraStep = 20; return false;
        }
        if (cameraStep == 20) {
            if (!"tucked".equals(menu.loadout().styleState(com.rexhub.createapparel.garment.GarmentSlot.TOP).styles().get("tuck"))) return false;
            mc.getSingleplayerServer().execute(() -> {
                mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).containerMenu.broadcastFullState();
                cameraStylesResent = true;
            });
            cameraStep = 21; cameraFrames = 0; return false;
        }
        if (cameraStep == 21) {
            if (!cameraStylesResent || ++cameraFrames < 5) return false;
            if (!"tucked".equals(menu.loadout().styleState(com.rexhub.createapparel.garment.GarmentSlot.TOP).styles().get("tuck")))
                throw new AssertionError("Full slot synchronization reset the trial garment style");
            screenshot("fashion-camera-style-selector.png");
            screen.children().stream().filter(com.rexhub.createapparel.client.screen.ColorButton.class::isInstance)
                    .map(com.rexhub.createapparel.client.screen.ColorButton.class::cast).findFirst().orElseThrow().onPress();
            cameraStep = 1; return false;
        }
        if (cameraStep == 1) {
            screenshot("fashion-camera-color-selector.png");
            screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_HOME, 0, 0);
            screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
            int x = left + PhotographyMenuLayout.SETTINGS_X + 20;
            int y = top + PhotographyMenuLayout.SETTINGS_Y + 7 * PhotographyMenuLayout.BUTTON_STEP + PhotographyMenuLayout.BUTTON_HEIGHT / 2;
            screen.mouseScrolled(x, y, 0, 1);
            screen.mouseScrolled(x, y, 0, -1);
            screen.mouseScrolled(x, y, 0, -1);
            mc.gameMode.handleInventoryMouseClick(menu.containerId, PhotographyMenu.INVENTORY_START, 0,
                    net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player);
            cameraStep = 2; return false;
        }
        if (cameraStep == 2) {
            if (menu.preview().layout().bodyYaw() != 15 || !menu.getSlot(PhotographyMenu.RESULT_SLOT).hasItem()) return false;
            if (++cameraFrames < 4) return false;
            screenshot("fashion-camera-paid-preview.png");
            if (!capture(menu.preview(), 2, 1, "fashion-photo-rotated.png")) return false;
            heardTrade = false;
            mc.gameMode.handleInventoryMouseClick(menu.containerId, PhotographyMenu.RESULT_SLOT, 0,
                    net.minecraft.world.inventory.ClickType.PICKUP, mc.player);
            cameraStep = 3; return false;
        }
        if (cameraStep == 3) {
            var photo = AdvertisingPhotoData.read(menu.getCarried());
            if (photo == null || !heardTrade) return false;
            if (photo.layout().bodyYaw() != 15 || menu.getSlot(PhotographyMenu.PAYMENT_SLOT).getItem().getCount() != 64 - menu.cost())
                throw new AssertionError("Camera trade lost rotation or charged the wrong fee");
            if (!"tucked".equals(photo.loadout(com.rexhub.createapparel.client.garment.ClientGarmentAssets::getDefinition)
                    .styleState(com.rexhub.createapparel.garment.GarmentSlot.TOP).styles().get("tuck")))
                throw new AssertionError("The issued photo lost the selected garment style");
            mc.gameMode.handleInventoryMouseClick(menu.containerId, PhotographyMenu.INVENTORY_START, 0,
                    net.minecraft.world.inventory.ClickType.PICKUP, mc.player);
            cameraStep = 4; return false;
        }
        if (cameraStep == 4) {
            if (!menu.getCarried().isEmpty()) return false;
            mc.options.guiScale().set(3);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 960, 720); mc.resizeDisplay();
            cameraStep = 5; cameraFrames = 0; return false;
        }
        if (cameraStep == 5) {
            if (++cameraFrames < 4) return false;
            if (mc.getWindow().getGuiScaledWidth() != 320 || mc.getWindow().getGuiScaledHeight() != 240 || left < 0 || top < 0)
                throw new AssertionError("Camera does not fit the minimum vanilla GUI dimensions");
            screenshot("fashion-camera-compact.png");
            mc.options.guiScale().set(2);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720); mc.resizeDisplay();
            cameraStep = 6; cameraFrames = 0; return false;
        }
        return ++cameraFrames >= 4;
    }
    private static void transferClothing(PhotographyScreen screen, int source, int target, int left, int top) {
        for (int index : new int[]{source, target}) {
            var slot = screen.getMenu().getSlot(index);
            int x = left + slot.x + 8, y = top + slot.y + 8;
            screen.mouseClicked(x, y, 0);
            screen.mouseDragged(x, y, 0, 0, 0);
            screen.mouseReleased(x, y, 0);
        }
    }
    private static Path output(String name) { return Path.of(System.getProperty("apparel.fashionTest.projectDir"), "build", System.getProperty("apparel.screenFolder", ""), name); }
    static void screenshot(String name) throws java.io.IOException {
        try (var pixels = net.minecraft.client.Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) { pixels.writeToFile(output(name)); }
    }

    private static void showPonder(Minecraft mc, net.minecraft.world.item.Item item, int time) {
        var ui = PonderUI.of(item.getDefaultInstance());
        mc.setScreen(ui);
        ui.seekToTime(time);
    }

    private static volatile int[] shoppers;
    private static boolean shoppersRendered;

    private static void spawnShoppers(net.minecraft.server.level.ServerLevel level) {
        var models = new ItemStack[]{com.simibubi.create.AllItems.SHOPPING_LIST.asStack(),
                com.simibubi.create.AllItems.SHOPPING_LIST.asStack(), new ItemStack(ShoppingBags.ITEMS.get(65).get()),
                com.simibubi.create.content.logistics.box.PackageItem.containing(java.util.List.of(new ItemStack(Items.APPLE))),
                new ItemStack(Items.APPLE), new ItemStack(Items.POTION)};
        int[] ids = new int[models.length];
        for (int i = 0; i < models.length; i++) {
            var shopper = Objects.requireNonNull(ModEntities.CITIZEN.get().create(level));
            shopper.setNoAi(true);
            shopper.setPos(i - 2, -60, -6);
            shopper.citizenState().loadout().setStackInSlot(com.rexhub.createapparel.garment.GarmentSlot.TOP.ordinal(),
                    new ItemStack(com.rexhub.createapparel.init.ModItems.SHIRT_LONGSLEEVES.get()));
            var motion = switch (i) {
                case 1 -> ShoppingVisual.Motion.HANDOFF;
                case 4 -> ShoppingVisual.Motion.EAT;
                case 5 -> ShoppingVisual.Motion.DRINK;
                default -> ShoppingVisual.Motion.CARRY;
            };
            shopper.showShoppingVisual(ShoppingVisual.of(models[i], motion, level.getGameTime() + 60));
            level.addFreshEntity(shopper);
            ids[i] = shopper.getId();
        }
        shoppers = ids;
    }

    @SubscribeEvent
    public static void renderShoppers(net.neoforged.neoforge.client.event.ScreenEvent.Render.Pre event) {
        if (stage != 120 || shoppers == null) return;
        var mc = Minecraft.getInstance();
        var graphics = event.getGuiGraphics();
        event.setCanceled(true);
        int width = event.getScreen().width;
        int height = event.getScreen().height;
        graphics.fill(0, 0, width, height, 0xff80868b);
        for (int i = 0; i < shoppers.length; i++) {
            if (!(mc.level.getEntity(shoppers[i]) instanceof Citizen citizen)) return;
            var visual = citizen.shoppingVisual();
            if (visual.item().isEmpty() || !visual.item().getComponentsPatch().isEmpty() || !citizen.getMainHandItem().isEmpty())
                throw new AssertionError("Missing or unsafe display item " + i);
            int x = (2 * i + 1) * width / 12;
            citizen.yBodyRot = citizen.yBodyRotO = i == 5 ? 255 : i == 0 ? 190 : 205;
            if (i == 1) citizen.showShoppingVisual(ShoppingVisual.of(visual.item(), visual.motion(), mc.level.getGameTime() + 3));
            var pose = new org.joml.Quaternionf().rotateZ((float) Math.PI);
            com.rexhub.createapparel.client.renderer.CitizenRenderer.withPreview(() ->
                    net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(
                            graphics, x, height / 2 + 80, 78, new org.joml.Vector3f(), pose, new org.joml.Quaternionf(), citizen));
        }
        shoppersRendered = true;
    }
}
