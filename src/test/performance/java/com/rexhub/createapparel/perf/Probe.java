package com.rexhub.createapparel.perf;

import java.util.*;

public final class Probe {
    public static final boolean PROFILE = "profile".equals(System.getProperty("bench.mode"));
    public static volatile boolean live;
    public static long visible, movingRacks;
    public static boolean measuringServer() {
        return live && net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer().isSameThread();
    }
    public static int forced = -1;
    private static final long[] draws = new long[8];
    private static final long[] displays = new long[6];
    public static void display(int type, boolean reflection){
        if(live) displays[type+(reflection?3:0)]++;
    }
    public static int draw(int lod, boolean reflection) {
        if (forced >= 0) lod = forced;
        if (live) draws[lod + (reflection ? 4 : 0)]++;
        return lod;
    }
    private static final Map<Object,Long> last = new IdentityHashMap<>();
    private static final List<Long> intervals = new ArrayList<>();
    public static void publication(Object cache) {
        if(!live) return;
        long time = System.nanoTime();
        var prior = last.put(cache,time);
        if(prior != null) intervals.add(time-prior);
    }
    private static long vram;
    public static void start() {
        vram=BatchTrace.availableKiB();
        BatchTrace.start();
        MirrorProbe.start();
        if ("material_distant".equals(System.getProperty("bench.flex"))) FarSuit.start();
        last.clear();
        intervals.clear();
        visible=0;
        movingRacks=0;
        Arrays.fill(draws, 0);
        Arrays.fill(displays,0);
        live = true;
        if (PROFILE) Trace.start();
    }
    public static void end(Map<String,Object> result) {
        BatchTrace.stop(result);
        PageProbe.finish(result);
        if(System.getProperty("bench.batch","").matches("mat(oc|sup|dm).*")) MirrorProbe.finish(result);
        if ("material_distant".equals(System.getProperty("bench.flex"))) FarSuit.end(result);
        if (vram >= 0) {
            result.put("freeVRAMKiB",vram);
            result.put("freeVRAMEndKiB",BatchTrace.availableKiB());
        }
        if (PROFILE) Trace.end(result);
        else if (!intervals.isEmpty()) result.put("publicationNs", List.copyOf(intervals));
        last.clear();
        live = false;
        result.put("passedCull",visible);
        result.put("lodMainMirror", draws);
        result.put("displayMainMirror", displays);
    }
}
