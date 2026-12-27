package com.rexhub.createapparel.citizen.population;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.perf.Probe;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.lang.management.ManagementFactory;
import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;
import com.sun.management.GarbageCollectionNotificationInfo;

@Mod.EventBusSubscriber(modid = CreateApparel.MOD_ID, value = Dist.CLIENT)
public final class Baseline {
    static final int HEIGHT = Integer.getInteger("bench.height", 720);
    static final int SECONDS = Integer.getInteger("bench.seconds", 30);
    static final int WARM = Integer.getInteger("bench.warmup", 200);
    static final int MIN = Integer.getInteger("bench.frames", 1000);
    static final Path DIR = Path.of(System.getProperty("apparel.gaugeTest.projectDir"), "build/performance/phase0",
            System.getProperty("bench.batch","base"), System.getProperty("bench.mode","performance")+"-"+HEIGHT+"-"+WARM+"-"+SECONDS+"-"+MIN);
    static final Queue<String> cases = new ArrayDeque<>();
    static final Queue<Long> gc = new ConcurrentLinkedQueue<>(), ticks = new ConcurrentLinkedQueue<>();
    static final List<Long> frames = new ArrayList<>();
    static final com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    static volatile int stage;
    static volatile Throwable failure;
    static int elapsed, loaded, inRange;
    static long start, prev, heap, peak, alloc, tickStart;
    static String id;
    static long used() {return Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();}
    static long allocated() {return Arrays.stream(threads.getThreadAllocatedBytes(threads.getAllThreadIds())).sum();}
    static void fail(Throwable e) {
        stage=99;
        LogUtils.getLogger().error("PHASE0_FAILED {}",id,e);
        Minecraft.getInstance().stop();
    }
    static void init(Minecraft mc) throws Exception {
        Files.createDirectories(DIR);
        var list = Arrays.asList(System.getProperty("phase0").split(","));
        for(int i=1;i<=Integer.getInteger("bench.repeat",1);i++){
            for(String name:list) {
                if(i>1 && !Set.of(System.getProperty("bench.major",String.join(",",list)).split(",")).contains(name)) continue;
                if (!name.matches("[A-Za-z0-9_]+")) throw new IllegalArgumentException(name);
                if (!Files.exists(DIR.resolve(name+"-"+i+".json"))) cases.add(name+"-"+i);
            }
            Collections.reverse(list);
        }
        for(var bean:ManagementFactory.getGarbageCollectorMXBeans()) ((NotificationEmitter)bean).addNotificationListener((n,h)->{
            if(stage==4 && n.getType().equals(GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION))
                gc.add(GarbageCollectionNotificationInfo.from((CompositeData)n.getUserData()).getGcInfo().getDuration());
        },null,null);
        mc.options.pauseOnLostFocus=false;
        mc.options.renderDistance().set(6); mc.options.simulationDistance().set(6);
        mc.options.entityDistanceScaling().set(2.0); mc.options.fov().set(70);
        mc.options.bobView().set(false); mc.options.framerateLimit().set(260); mc.options.enableVsync().set(false);
        mc.options.hideGui=true;
        if(HEIGHT==1080) {
            long window=mc.getWindow().getWindow();
            org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(window,org.lwjgl.glfw.GLFW.GLFW_DECORATED,0);
            org.lwjgl.glfw.GLFW.glfwSetWindowPos(window,0,0);
        }
        org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),HEIGHT*16/9,HEIGHT);
        mc.resizeDisplay();
        stage=1;
        if(System.getProperty("bench.world")!=null) {
            String copy=System.getProperty("bench.world");
            if(!copy.matches("phase0-shop-[0-9]+")||!list.equals(List.of("SHOP"))) throw new IllegalArgumentException(copy);
            mc.createWorldOpenFlows().loadLevel(new net.minecraft.client.gui.screens.TitleScreen(),copy);
            return;
        }
        mc.createWorldOpenFlows().createFreshLevel("baseline-"+System.nanoTime(),
                new LevelSettings("Baseline",GameType.CREATIVE,false,net.minecraft.world.Difficulty.PEACEFUL,false,
                        new GameRules(),WorldDataConfiguration.DEFAULT), new WorldOptions(86,false,false),
                a->a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    private static boolean retriedSize;

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || stage==99 || System.getProperty("phase0")==null) return;
        Minecraft mc=Minecraft.getInstance();
        try {
            if(failure!=null) throw failure;
            if(mc.getOverlay()!=null) return;
            if(stage==0 && mc.screen!=null) {init(mc); return;}
            var server=mc.getSingleplayerServer();
            if(server==null || mc.level==null || mc.player==null) return;
            if(stage==3 && id.startsWith("DM_1_ride_")) MannequinChecks.passenger(mc,elapsed);
            if(stage==3 && id.startsWith("DM_1_change_")) MannequinChecks.tick(mc, elapsed);
            if(stage==3 && elapsed==160 && id.contains("Fixed-") && "material_identical".equals(System.getProperty("bench.flex"))) NearChecks.run(mc);
            if(stage==3 && id.startsWith("Mreload-")) MirrorReloadChecks.tick(mc, elapsed);
            if(stage==3 && id.startsWith("RQA-")) RackChecks.client(mc, elapsed);
            if(stage==3 && id.startsWith("DR_1_edit_sale-")) RackChecks.quote(mc, elapsed);
            if(stage==1) {
                mc.setScreen(null);
                if ("material_distant".equals(System.getProperty("bench.flex"))) com.rexhub.createapparel.perf.FarSuit.clear();
                id=cases.poll();
                retriedSize=false;
                if(id==null) {
                    stage=99; LogUtils.getLogger().info("PHASE0_COMPLETE"); mc.stop(); return;
                }
                stage=2;
                mc.options.framerateLimit().set(id.startsWith("Mlong-") ? 120 : id.startsWith("Mhold-") ? 60 : 260);
                mc.options.hideGui=!id.startsWith("DR_1_tag_sale-") && !id.startsWith("DR_1_edit_sale-");
                LogUtils.getLogger().info("PHASE0_SETUP {}",id);
                server.execute(()->{
                    try {
                        com.rexhub.createapparel.perf.CommerceTrace.clear();
                        Scene.setup(server.overworld(),id.split("-")[0]);
                        elapsed=0; stage=3;
                    } catch(Throwable ex){failure=ex;}
                });
            } else if(stage==3 && ++elapsed>=WARM && mc.screen==null) {
                if(id.startsWith("DR_") && id.contains("_sale-")) {
                    for(var rack:Fixtures.racks) {
                        var be=mc.level.getBlockEntity(rack.getBlockPos());
                        if(!(be instanceof com.rexhub.createapparel.block.entity.ClothingRackBlockEntity client)
                                || !client.display().active() || !client.display().sample().is(com.rexhub.createapparel.init.ModItems.T_SHIRT.get()))
                            throw new IllegalStateException("Sale sample not synchronized");
                    }
                }
                if (Scene.vertexRun() && !retriedSize && (mc.getWindow().getHeight()!=HEIGHT || mc.getWindow().getWidth()!=HEIGHT*16/9)) {
                    retriedSize=true;
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), HEIGHT*16/9, HEIGHT);
                    mc.resizeDisplay();
                    elapsed=0;
                    return;
                }
                if(mc.getWindow().getHeight()!=HEIGHT || mc.getWindow().getWidth()!=HEIGHT*16/9)
                    throw new IllegalStateException("Unexpected framebuffer "+mc.getWindow().getWidth()+"x"+mc.getWindow().getHeight());
                if(Scene.name.endsWith("layer")){
                    int coats=0;
                    for(var entity:mc.level.entitiesForRendering())
                        if(entity instanceof com.rexhub.createapparel.entity.Mannequin m
                                && !m.mannequinState().loadout().getStack(com.rexhub.createapparel.garment.GarmentSlot.COAT).isEmpty()) coats++;
                    if(coats!=Fixtures.displays) throw new IllegalStateException("Client coats "+coats);
                }
                var citizens=CitizenRenderClientChecks.clientCitizens();
                loaded=citizens.size();
                inRange=(int)citizens.stream().filter(c->c.shouldRenderAtSqrDistance(c.distanceToSqr(mc.player))).count();
                frames.clear(); ticks.clear(); gc.clear();
                alloc=allocated(); heap=peak=used();
                stage=5;
            } else if(stage==3 && Probe.PROFILE && id.startsWith("DR_128-")) {
                if(elapsed==70) com.rexhub.createapparel.perf.SectionProbe.start();
                if(elapsed>=80 && elapsed<=160 && elapsed%10==0)
                    for(int x=-2;x<=1;x++) for(int z=1;z<=3;z++) mc.levelRenderer.setSectionDirty(x,-4,z);
                if(elapsed==190) com.rexhub.createapparel.perf.SectionProbe.stop();
            }
        } catch(Throwable ex){fail(ex);}
    }

    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event) {
        if(stage<3 || stage>5) return;
        if(event.phase==TickEvent.Phase.START) {
            tickStart=stage==4?System.nanoTime():0;
            Scene.step(event.getServer().overworld());
        } else if(stage==4 && tickStart!=0) ticks.add(System.nanoTime()-tickStart);
    }

    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e) {
        if(e.phase==TickEvent.Phase.START) {
            if(stage==4 && Probe.PROFILE) com.rexhub.createapparel.perf.Trace.worldStart();
            return;
        }
        if(stage==5) {
            if(id.startsWith("Cmany-") || id.contains("_cold_")) com.rexhub.createapparel.client.garment.RuntimeGarmentTextureCache.clear();
            Probe.start(); start=prev=System.nanoTime(); stage=4; return;
        }
        if(stage!=4) return;
        if(Probe.PROFILE) {
            com.rexhub.createapparel.perf.Trace.worldEnd();
            com.rexhub.createapparel.perf.BatchTrace.frameEnd();
        }
        long now=System.nanoTime();
        frames.add(now-prev); prev=now; peak=Math.max(peak,used());
        if(SECONDS>=600) Stability.sample(now);
        if(Probe.PROFILE) com.rexhub.createapparel.perf.Trace.next();
        if(now-start<SECONDS*1000000000L || frames.size()<MIN) return;
        stage=2;
        try {
            var result=new LinkedHashMap<String,Object>();
            Probe.end(result);
            if(SECONDS>=600) Stability.finish(result);
            if(id.startsWith("DM_1_ride_")) result.put("passengerTravel",MannequinChecks.travel());
            if(id.startsWith("DM_1_change_")) MannequinChecks.finish(result);
            if(id.contains("Fixed-") && "material_identical".equals(System.getProperty("bench.flex"))) result.put("pixelPairs",NearChecks.checked);
            if(id.startsWith("Mreload-")) MirrorReloadChecks.finish(result);
            if(id.startsWith("RQA-")) RackChecks.finish(result);
            if(id.startsWith("DR_1_edit_sale-")) result.put("checkedSales", RackChecks.checkedSales());
            if(id.startsWith("DR_1_tag_sale-") && Probe.PROFILE
                    && (!(result.get("timers") instanceof Map<?, ?> timers) || !timers.containsKey("priceDraw")))
                throw new IllegalStateException("Price tag not rendered");
            result.put("heap",List.of(heap,used(),peak,Runtime.getRuntime().maxMemory()));
            result.put("allocated",allocated()-alloc);
            result.put("framesNs",frames); result.put("ticksNs",ticks); result.put("gcMs",gc);
            result.put("id",id); result.put("loaded",loaded); result.put("inRange",inRange);
            result.put("serverCount",Scene.people.size()+Fixtures.stores.size()+2*Fixtures.orders.size());
            result.put("commerce",com.rexhub.createapparel.perf.CommerceTrace.copy());
            int drops=0;
            for(var entity:Minecraft.getInstance().level.entitiesForRendering())
                if(entity instanceof net.minecraft.world.entity.item.ItemEntity) drops++;
            result.put("droppedItems",drops);
            if (System.getProperty("bench.batch", "").startsWith("rack") || Scene.vertexRun()) {
                int packages = 0;
                for (var entity : Minecraft.getInstance().level.entitiesForRendering())
                    if (entity instanceof com.simibubi.create.content.logistics.box.PackageEntity) packages++;
                result.put("packages", packages);
                if (Scene.vertexRun() && !id.startsWith("W") && (packages != 0 || drops != 0))
                    throw new IllegalStateException("Unexpected package or item in " + id);
                if (id.startsWith("D") && packages != 0) throw new IllegalStateException("Unexpected package in display scene");
            }
            if (Scene.vertexRun()) {
                var window = Minecraft.getInstance().getWindow();
                if (window.getHeight()!=HEIGHT || window.getWidth()!=HEIGHT*16/9)
                    throw new IllegalStateException("Framebuffer changed during measurement");
                result.put("retriedSize", retriedSize);
            }
            result.put("actualHeight",Minecraft.getInstance().getWindow().getHeight());
            result.put("mode",Probe.PROFILE?"profile":"performance");
            result.put("warmup",elapsed);
            result.put("gpu",GL11.glGetString(GL11.GL_RENDERER)+" "+GL11.glGetString(GL11.GL_VERSION));
            result.put("jvm",ManagementFactory.getRuntimeMXBean().getInputArguments());
            result.put("mods",net.minecraftforge.fml.ModList.get().getMods().stream().map(m->m.getModId()+"@"+m.getVersion()).toList());
            if(Probe.PROFILE && id.startsWith("DR_128-")) {
                result.put("sectionNs",com.rexhub.createapparel.perf.SectionProbe.times());
                com.rexhub.createapparel.client.renderer.RackGeometryChecks.cost(Minecraft.getInstance(),
                        Fixtures.racks.stream().map(r -> r.getBlockPos()).toList(), result);
            }
            Path temp=DIR.resolve(id+".tmp");
            Files.writeString(temp,new Gson().toJson(result));
            Files.move(temp,DIR.resolve(id+".json"),StandardCopyOption.ATOMIC_MOVE);
            LogUtils.getLogger().info("PHASE0_RESULT {} {} fps loaded={}",id,frames.size()*1e9/(now-start),loaded);
            var mc=Minecraft.getInstance();
            if(Boolean.getBoolean("bench.shot")) try(var shot=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                shot.writeToFile(DIR.resolve(id+".png"));
            }
            stage=1;
        } catch(Throwable ex){fail(ex);}
    }
}
