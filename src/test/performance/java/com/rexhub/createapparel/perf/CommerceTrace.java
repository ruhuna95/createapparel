package com.rexhub.createapparel.perf;

import net.minecraft.core.BlockPos;
import java.util.*;

public final class CommerceTrace {
    static final Map<String,Long> counts=new TreeMap<>();
    static final Map<String,Set<BlockPos>> lookups=new HashMap<>();
    static final Set<BlockPos> ranges=new HashSet<>();
    static boolean choosing;
    static long lastTick;
    public static void clear(){counts.clear(); ranges.clear(); lookups.clear(); choosing=false;}
    public static Map<String,Long> copy(){return new TreeMap<>(counts);}
    public static void add(String key,long n){if(Probe.live) counts.merge(key,n,Long::sum);}
    public static long begin(){
        if(!Probe.live) return 0;
        lookups.values().forEach(Set::clear);
        choosing=true;
        return System.nanoTime();
    }
    public static void end(long start){
        choosing=false;
        if(start!=0){
            add("chooseNs",System.nanoTime()-start);
            add("choose",1);
        }
    }
    public static long clock(String key, BlockPos pos){
        if(!choosing)return 0;
        boolean duplicate=lookups.getOrDefault(key,Set.of()).contains(pos);
        lookup(key,pos);
        long t=System.nanoTime();
        return duplicate?-t:t;
    }
    public static void elapsed(String key,long start){
        if(start==0)return;
        long ns=System.nanoTime()-Math.abs(start);
        add(key+"Ns",ns);
        if(start<0)add(key+"DuplicateNs",ns);
    }
    public static void lookup(String key,BlockPos pos){
        if(!choosing)return;
        add(key,1);
        if(!lookups.computeIfAbsent(key,k->new HashSet<>()).add(pos)) add(key+"Duplicate",1);
    }
    public static void search(BlockPos center,long tick){
        if(!Probe.live) return;
        if(lastTick!=tick){
            ranges.clear(); lastTick=tick; add("searchTicks",1);
        }
        add("search",1);
        if(!ranges.add(center)) add("duplicateRange",1);
    }
}
