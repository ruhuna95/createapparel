package com.rexhub.createapparel.perf;

import java.util.*;

public final class PageProbe {
    private static final List<List<Integer>> frames=new ArrayList<>();
    private static int hits,misses,uploaded,bytes;
    public static void head(boolean hit){if(Probe.live){if(hit)hits++;else misses++;}}
    public static void upload(int size){if(Probe.live){uploaded++;bytes+=size;}}
    public static void frame(int heads,int live,int queue){
        if(Probe.live){
            if(uploaded>8||heads>128||live+queue>225)throw new AssertionError("Atlas limit");
            frames.add(List.of(heads,live,queue,hits,misses,uploaded,bytes));
        }
        hits=misses=uploaded=bytes=0;
    }
    public static void finish(Map<String,Object> result){
        if(!frames.isEmpty())result.put("pages",List.copyOf(frames));
        frames.clear();
    }
}
