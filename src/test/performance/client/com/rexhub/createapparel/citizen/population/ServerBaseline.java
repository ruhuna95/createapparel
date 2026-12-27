package com.rexhub.createapparel.citizen.population;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.CreateApparel;
import com.rexhub.createapparel.citizen.route.CitizenActivityScheduler;
import com.rexhub.createapparel.commerce.Store;
import com.rexhub.createapparel.commerce.Currency;
import com.rexhub.createapparel.commerce.Offer;
import com.rexhub.createapparel.entity.*;
import com.rexhub.createapparel.init.ModEntities;
import com.rexhub.createapparel.perf.CommerceTrace;
import com.rexhub.createapparel.perf.Probe;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.*;
import java.nio.file.*;
import java.util.*;
import java.lang.management.ManagementFactory;

@GameTestHolder(CreateApparel.MOD_ID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid=CreateApparel.MOD_ID)
public final class ServerBaseline {
    static final List<Citizen> people=new ArrayList<>();
    static final List<Store> stores=new ArrayList<>();
    static final List<Store.Order> orders=new ArrayList<>();
    static final List<Long> times=new ArrayList<>();
    static final Queue<String> cases=new ArrayDeque<>();
    static final int SECONDS=Integer.getInteger("bench.seconds",30),WARM=Integer.getInteger("bench.warmup",200);
    static GameTestHelper test;
    static ServerLevel level;
    static BlockPos center;
    static Path dir;
    static String name,id;
    static int elapsed,selected,offers,available;
    static long start,tickStart,ready,used,peak,alloc,gc,gcMs;
    static boolean receiving;
    static final com.sun.management.ThreadMXBean threads=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    static long allocated(){return Arrays.stream(threads.getThreadAllocatedBytes(threads.getAllThreadIds())).sum();}
    static long heap(){return Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();}
    static long collections(){return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b->b.getCollectionCount()).sum();}
    static long pause(){return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b->b.getCollectionTime()).sum();}

    @GameTest(template="citizen_behavior",batch="apparel_baseline",timeoutTicks=1000000)
    public static void baseline(GameTestHelper helper){
        test=helper; level=helper.getLevel();
        dir=Path.of(System.getProperty("apparel.gaugeTest.projectDir"),"build/performance/phase0",
                System.getProperty("bench.batch","base"),"server-"+System.getProperty("bench.mode","performance")+"-"+WARM+"-"+SECONDS);
        var list=Arrays.asList(System.getProperty("phase0").split(","));
        for(int r=1;r<=Integer.getInteger("bench.repeat",1);r++){
            for(String n:list) if(r==1||Set.of(System.getProperty("bench.major","V100,V500,S06,Q50").split(",")).contains(n)){
                if(!n.matches("[A-Z0-9]+")) throw new IllegalArgumentException(n);
                if(!Files.exists(dir.resolve(n+"-"+r+".json"))) cases.add(n+"-"+r);
            }
            Collections.reverse(list);
        }
        center=test.absolutePos(new BlockPos(48,3,48));
        for(int x=-4;x<=4;x++) for(int z=-4;z<=4;z++)
            level.setChunkForced((center.getX()>>4)+x,(center.getZ()>>4)+z,true);
        for(var p:BlockPos.betweenClosed(center.offset(-44,-1,-44),center.offset(44,-1,44)))
            level.setBlock(p,Blocks.STONE.defaultBlockState(),2);
        level.setDayTime(6000); level.setWeatherParameters(1000000,0,false,false);
        for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOBLOCKDROPS))
            level.getGameRules().getRule(rule).set(false,level.getServer());
        setup();
    }

    static void setup(){
        people.forEach(Citizen::discard); people.clear();
        stores.forEach(Store::clear); stores.clear(); orders.clear();
        id=cases.poll();
        if(id==null){
            LogUtils.getLogger().info("PHASE0_SERVER_COMPLETE");
            test.succeed(); test=null; return;
        }
        LogUtils.getLogger().info("PHASE0_SERVER_SETUP {}",id);
        name=id.split("-")[0]; elapsed=offers=available=selected=0; receiving=false;
        int count=name.matches("[VIK][0-9]+")?Integer.parseInt(name.substring(1)):0;
        for(int i=0;i<count;i++){
            var c=Objects.requireNonNull(ModEntities.CITIZEN.get().create(level));
            c.setUUID(new UUID(85,i)); c.getRandom().setSeed(i);
            var p=center.offset(i%32*2-31,0,i/32*2-31);
            c.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);
            c.setInvulnerable(true);
            if(name.startsWith("V")) c.setBehavior(CitizenBehaviorState.anchored(CitizenBehaviorMode.WANDER,p,level.dimension(),8));
            else c.setNoAi(true);
            test.assertTrue(level.addFreshEntity(c),"Citizen joins"); people.add(c);
            if(name.startsWith("K")){
                level.setBlockAndUpdate(p,com.simibubi.create.AllBlocks.SEATS.get(net.minecraft.world.item.DyeColor.WHITE).getDefaultState());
                com.simibubi.create.content.contraptions.actors.seat.SeatBlock.sitDown(level,p,c);
            }
        }
        if(name.startsWith("S")||name.startsWith("Q")||name.startsWith("T")){
            int shops=switch(name){case "S04"->5;case "S05","S06"->10;default->1;};
            int size=switch(name){case "S02"->50;case "S03","S06"->100;case "S04"->20;case "TBUY","TSAVE","TWAIT"->1;default->10;};
            for(int i=0;i<shops;i++) stores.add(new Store(level,shops==1?center.south(5):center.offset(i%5*11-22,0,i/5*15),size,i%2==0));
        }
        if(name.equals("ROUTE")) setupRoute();
        ready=System.nanoTime();
    }
    private static CitizenGauge district(BlockPos origin, int radius, int target) {
        var pos = origin.south(radius + 2).above();
        level.setBlockAndUpdate(pos.south(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, com.rexhub.createapparel.init.ModBlocks.CITIZEN_GAUGE.get().defaultBlockState());
        var entity = (com.rexhub.createapparel.block.entity.CitizenGaugeBlockEntity) level.getBlockEntity(pos);
        entity.initialize(origin);
        var population = CitizenPopulationManager.get(level);
        var gauge = population.data().at(pos, 0);
        population.settings(gauge.id(), radius, target);
        return population.data().gauge(gauge.id());
    }

    private static void setupRoute() {
        var home = district(center, 4, 1);
        destination = district(center.east(16), 4, 0);
        var routes = com.rexhub.createapparel.citizen.route.CitizenRouteManager.get(level);
        UUID last = null;
        for (int offset : new int[]{-3, 0, 16, 19}) {
            var pos = center.east(offset);
            level.setBlockAndUpdate(pos, com.rexhub.createapparel.init.ModBlocks.CITIZEN_ROUTE_MARKER.get().defaultBlockState());
            var marker = routes.register((com.rexhub.createapparel.block.entity.CitizenRouteMarkerBlockEntity)
                    level.getBlockEntity(pos)).withRegion(.5, 1);
            routes.data().put(marker);
            if (last != null) routes.data().link(last, marker.id(), false);
            last = marker.id();
        }
        var citizen = Objects.requireNonNull(ModEntities.CITIZEN.get().create(level));
        citizen.setUUID(new UUID(86, 0));
        citizen.getRandom().setSeed(86);
        citizen.moveTo(center.getX()+.5, center.getY(), center.getZ()+.5, 0, 0);
        citizen.setOnGround(true);
        citizen.citizenState().setPopulation(CitizenPopulationState.DEFAULT.district(home.districtId(), 0));
        citizen.setBehavior(CitizenBehaviorState.walking());
        test.assertTrue(level.addFreshEntity(citizen), "Walker joins");
        CitizenActivityScheduler.get(level).forceActive(citizen, CitizenActivityScheduler.Reason.INTERACTION, 10000);
        people.add(citizen);
    }

    static CitizenGauge destination;
    static boolean visiting;
    static void step(){
        elapsed++;
        if(name.equals("ROUTE")) {
            var citizen = people.get(0);
            boolean inside = CitizenPopulationManager.get(level).data().owns(destination, citizen.position());
            if (inside) CommerceTrace.add("visitingTicks", 1);
            if (inside && !visiting) CommerceTrace.add("arrivals", 1);
            visiting = inside;
        }
        if(stores.isEmpty()) return;
        if(elapsed%10==0) stores.forEach(Store::keepAlive);
        if(elapsed==30){
            for(var store:stores) store.verify();
            Store first=stores.get(0);
            if(name.startsWith("S")){
                var buyer=first.buyer();
                buyer.moveTo(center.getX()+.5,center.getY(),center.getZ()+.5);
                people.add(buyer);
                var candidates=Offer.nearby(level,buyer.position(),32);
                offers=candidates.size();
                available=(int)candidates.stream().filter(o->o.stocked(level)).count();
                int expected=switch(name){case "S01"->10;case "S02"->50;case "S06"->1000;default->100;};
                test.assertTrue(offers==Math.min(64,expected) && available==offers,"Stocked offers "+available+"/"+offers+" of "+expected);
            } else if(name.startsWith("Q")){
                for(int i=0;i<Integer.parseInt(name.substring(1));i++){
                    var c=first.spawn(center.offset(i%10-5,0,i/10),true);
                    var order=new Store.Order(first,c);
                    order.waitFor(i); orders.add(order); people.add(c);
                }
            } else {
                if(!name.equals("TX")){
                    if(name.equals("TWAIT")) first.obstruct();
                    int buyers=name.equals("TSAVE")?50:1;
                    var population=CitizenPopulationManager.get(level);
                    if(name.equals("TSAVE")) district(center.south(5),24,buyers);
                    for(int i=0;i<buyers;i++){
                        var c=first.buyer();
                        c.moveTo(center.getX()-3.5+(i%10)*1.5,center.getY(),center.getZ()+5.5+(i/10)*2);
                        people.add(c);
                        if(name.equals("TSAVE")){
                            population.update(c);
                            test.assertTrue(c.citizenState().population().districtId()!=null,"Savings district");
                            first.shopping(c,true);
                        }
                    }
                    return;
                }
                first.displays();
                var c=first.spawn(center.offset(0,0,6),true);
                c.wallet().currency(Currency.current()); c.wallet().set(500);
                orders.add(new Store.Order(first,c)); people.add(c);
            }
        }
        if(elapsed<31) return;
        if(name.startsWith("S")){
            var buyer=people.get(0);
            buyer.moveTo(center.getX()+.5,center.getY(),center.getZ()+.5);
            buyer.setDeltaMovement(0,0,0);
            if(Store.select(buyer)) selected++;
        }
        if(name.startsWith("Q")) for(int i=0;i<orders.size();i++){
            var order=orders.get(i);
            if(order.tick()) order.waitFor(i);
        }
        if((name.equals("TBUY")||name.equals("TWAIT"))&&elapsed%20==0){
            var c=people.get(0);
            if(c.shopping().idle()){
                c.intents().cancel();
                c.moveTo(center.getX()-3.5,center.getY(),center.getZ()+5.5);
                if(name.equals("TWAIT")) stores.get(0).shopping(c,false);
                else if(Store.select(c)) selected++;
            }
        }
        if(name.equals("TX")){
            var order=orders.get(0);
            if(receiving) receiving=!order.tick();
            else if(elapsed%20==0) receiving=order.buy();
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void begin(TickEvent.ServerTickEvent e){
        if(test==null||e.phase!=TickEvent.Phase.START) return;
        long remaining=tickStart+50000000L-System.nanoTime();
        if(remaining>0) java.util.concurrent.locks.LockSupport.parkNanos(remaining);
        tickStart=System.nanoTime();
        try {step();}catch(Throwable t){error(t);}
    }
    static void error(Throwable t){
        LogUtils.getLogger().error("PHASE0_SERVER_FAILED {}",id,t);
        var h=test; test=null; h.fail(t.toString());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent e){
        if(test==null||e.phase!=TickEvent.Phase.END||elapsed==0) return;
        try{
            long now=System.nanoTime();
            var metrics=CitizenPopulationManager.get(level).metrics();
            if(!Probe.live){
                if(elapsed<Math.max(WARM,32)||now-ready<WARM*50000000L) return;
                if(Probe.PROFILE) metrics.start();
                times.clear(); CommerceTrace.clear(); selected=0;
                peak=used=heap(); alloc=allocated(); gc=collections(); gcMs=pause();
                start=System.nanoTime(); Probe.live=true; return;
            }
            times.add(now-tickStart); peak=Math.max(peak,heap());
            if(now-start<SECONDS*1000000000L || times.size()<SECONDS*20) return;
            Probe.live=false;
            var out=new LinkedHashMap<String,Object>();
            out.put("id",id); out.put("ticksNs",times); out.put("wallNs",now-start);
            out.put("heap",List.of(used,heap(),peak,Runtime.getRuntime().maxMemory()));
            out.put("allocated",allocated()-alloc); out.put("collections",collections()-gc); out.put("pauseMs",pause()-gcMs);
            out.put("commerce",CommerceTrace.copy()); out.put("selected",selected); out.put("offers",offers); out.put("stocked",available);
            out.put("currency",Currency.current().unit());
            out.put("jvm",ManagementFactory.getRuntimeMXBean().getInputArguments());
            out.put("mods",net.minecraftforge.fml.ModList.get().getMods().stream().map(m->m.getModId()+"@"+m.getVersion()).toList());
            var scheduler=CitizenActivityScheduler.get(level);
            out.put("active",scheduler.activeCount()); out.put("tracked",scheduler.loadedCitizenCount());
            out.put("loaded",people.size()+stores.size());
            test.assertTrue(people.stream().allMatch(c->c.isAlive()&&c.tickCount>=times.size()),"Citizen tick count");
            if(Probe.PROFILE){out.put("profile",metrics.summary()); metrics.stop();}
            if(Probe.PROFILE && name.equals("TSAVE"))
                test.assertTrue(CommerceTrace.copy().getOrDefault("savingsCheck",0L)>0,"Savings checks");
            Files.createDirectories(dir);
            Path tmp=dir.resolve(id+".tmp");
            Files.writeString(tmp,new Gson().toJson(out));
            Files.move(tmp,dir.resolve(id+".json"),StandardCopyOption.ATOMIC_MOVE);
            LogUtils.getLogger().info("PHASE0_SERVER_RESULT {} ticks={} {}",id,times.size(),CommerceTrace.copy());
            if(name.startsWith("K")) for(var c:people) level.setBlock(c.blockPosition(),Blocks.AIR.defaultBlockState(),2);
            setup();
        }catch(Throwable t){error(t);}
    }
}
