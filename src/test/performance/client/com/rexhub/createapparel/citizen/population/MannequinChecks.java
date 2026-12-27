package com.rexhub.createapparel.citizen.population;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets;
import com.rexhub.createapparel.client.garment.LoadoutRenderSnapshot;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.entity.PosePreset;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.Minecraft;
import java.util.*;
import java.util.concurrent.CompletableFuture;

final class MannequinChecks {
    private static LoadoutRenderSnapshot initial, changed;
    private static Object standing;
    private static PosePreset original;
    private static long generation;
    private static Mannequin before;
    private static CompletableFuture<Void> reload;
    private static final List<String> passed = new ArrayList<>();

    private static double minX,maxX;
    static void passenger(Minecraft mc,int tick) {
        if(tick==30) { minX=Double.POSITIVE_INFINITY; maxX=Double.NEGATIVE_INFINITY; }
        if(tick<30)return;
        for(var entity:mc.level.entitiesForRendering()) {
            if(entity instanceof Mannequin && entity.getVehicle() instanceof com.simibubi.create.content.contraptions.OrientedContraptionEntity) {
                minX=Math.min(minX,entity.getX());
                maxX=Math.max(maxX,entity.getX());
            }
        }
    }

    static double travel() {
        if(maxX-minX<3) throw new AssertionError("Create passenger travel "+(maxX-minX));
        return maxX-minX;
    }

    private static void check(String key, boolean condition) {
        if (!condition) throw new AssertionError(key);
        passed.add(key);
    }

    private static Object field(Object owner, String key) throws ReflectiveOperationException {
        var f=owner.getClass().getDeclaredField(key);
        f.setAccessible(true);
        return f.get(owner);
    }

    private static Object baked(LoadoutRenderSnapshot snapshot) throws ReflectiveOperationException {
        var f=com.rexhub.createapparel.client.renderer.MannequinGeometry.class.getDeclaredField("RECENT");
        f.setAccessible(true);
        return field(((Map<?,?>)f.get(null)).get(snapshot),"geometry");
    }

    static void tick(Minecraft mc, int tick) throws ReflectiveOperationException {
        if (tick == 310) {
            check("depart", mc.level.getChunkSource().getChunkNow(0,0) == null);
            var server=mc.getSingleplayerServer();
            server.execute(() -> server.getPlayerList().getPlayers().get(0).connection.teleport(.5,-60,.5,0,10));
            return;
        }
        if (tick!=40 && tick!=60 && tick!=80 && tick!=100 && tick!=120 && tick!=140 && tick!=220 && tick!=440) return;
        var server=mc.getSingleplayerServer();
        var man=Fixtures.mannequins.get(0);
        Mannequin client=null;
        for (var e:mc.level.entitiesForRendering()) if (e instanceof Mannequin m) client=m;
        if (client==null) throw new AssertionError("Missing stand at "+tick);
        var state=client.mannequinState();
        var renderer=mc.getEntityRenderDispatcher().getRenderer(client);
        var cache=((Map<?,?>)field(renderer,"snapshots")).get(client);
        var snapshot=(LoadoutRenderSnapshot)field(cache,"snapshot");
        if (!snapshot.matches(state.loadout())) throw new AssertionError("Stale outfit at "+tick);
        var s=man.mannequinState();
        switch(tick) {
            case 40 -> {
                passed.clear();
                initial=snapshot;
                standing=baked(initial);
                check("warm",standing!=null);
                original=state.pose();
                server.execute(() -> s.setPose(PosePreset.WALKING,man.variant().form()));
            }
            case 60 -> {
                check("poseB",state.pose()==PosePreset.WALKING && state.pose()!=original && baked(snapshot)!=null && baked(snapshot)!=standing);
                server.execute(() -> s.setPose(original,man.variant().form()));
            }
            case 80 -> {
                check("poseA",state.pose()==original && baked(snapshot)==standing);
                server.execute(() -> {
                    s.setBodyRotationStep(3);
                    server.overworld().broadcastEntityEvent(man,(byte)32);
                });
            }
            case 100 -> {
                check("rotationHit",state.bodyRotationStep()==3 && client.lastHitTime()!=Long.MIN_VALUE && initial==snapshot && baked(snapshot)==standing);
                server.execute(() -> s.setLinkedRegister(new PurchasedRegisterRef(man.getUUID(),new UUID(0,86),
                        0,server.overworld().dimension().location(),man.blockPosition())));
            }
            case 120 -> {
                check("register",state.linkedRegister()!=null && initial==snapshot && baked(snapshot)==standing);
                server.execute(() -> {
                    s.setLinkedRegister(null);
                    s.loadout().deserializeNBT(EnvelopeRenderClientChecks.outfit(7).serializeNBT());
                    man.syncState();
                });
            }
            case 140 -> {
                check("outfit",state.linkedRegister()==null && initial!=snapshot && state.loadout().getStack(GarmentSlot.COAT).isEmpty());
                check("newShape",baked(snapshot)!=null && baked(snapshot)!=standing);
                changed=snapshot;
                generation=ClientGarmentAssets.INSTANCE.generation();
                reload=mc.reloadResourcePacks();
            }
            case 220 -> {
                check("reload",reload.isDone() && ClientGarmentAssets.INSTANCE.generation()!=generation && snapshot!=changed);
                reload.join();
                before=client;
                server.execute(() -> server.getPlayerList().getPlayers().get(0).connection.teleport(400,-60,.5,0,10));
            }
            case 440 -> check("return",before!=client && before.isRemoved() && before.getUUID().equals(client.getUUID())
                    && state.bodyRotationStep()==3 && state.loadout().getStack(GarmentSlot.COAT).isEmpty());
        }
    }

    static void finish(Map<String,Object> out) {
        if (passed.size()!=10) throw new AssertionError("Use --warmup 460");
        out.put("standChecks",List.copyOf(passed));
        initial=changed=null;
        standing=null;
        before=null;
        reload=null;
    }
}
