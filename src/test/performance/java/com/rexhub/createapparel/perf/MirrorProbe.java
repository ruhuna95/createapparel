package com.rexhub.createapparel.perf;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.*;

public final class MirrorProbe {
    private static final Map<String,Long> counters = new TreeMap<>();
    private static final Map<Object,Long> lastHidden = new HashMap<>(), recovering = new HashMap<>();
    private static final Map<Object,Long> lastPublished = new HashMap<>();
    private static final List<Long> visibleIntervals = new ArrayList<>(), recoveryFrames = new ArrayList<>(), ages = new ArrayList<>();
    public static String scene = "";
    private static final Map<Object,Long> lastBlocked = new HashMap<>(), opened = new HashMap<>(), openedTime = new HashMap<>();
    private static final List<Long> revealFrames = new ArrayList<>(), revealNs = new ArrayList<>();
    private static long frame;

    public static void start() {
        counters.clear();
        lastHidden.clear();
        recovering.clear();
        lastPublished.clear();
        lastBlocked.clear();
        opened.clear();
        openedTime.clear();
        revealFrames.clear();
        revealNs.clear();
        visibleIntervals.clear();
        recoveryFrames.clear();
        ages.clear();
    }

    public static void finish(Map<String,Object> result) {
        MirrorSamples.finish(result);
        result.put("occlusion",new TreeMap<>(counters));
        result.put("visibleIntervals",List.copyOf(visibleIntervals));
        result.put("visibleAge",List.copyOf(ages));
        result.put("revealFrames",List.copyOf(revealFrames));
        result.put("revealNs",List.copyOf(revealNs));
        result.put("recoveryFrames",List.copyOf(recoveryFrames));
        start();
    }

    public static void add(String key) {
        if(Probe.live)counters.merge(key,1L,Long::sum);
    }

    private static boolean blocked(BlockPos pos) {
        return switch(scene) {
            case "W08_wall", "W08_mix", "W08_eye" -> pos.getZ()==32;
            case "M09","M10","M10P","Mreload" -> true;
            case "Mside" -> pos.getZ()==8;
            case "Mhold","Mlong","Mbusy" -> pos.getZ()>=8 && !Minecraft.getInstance().level.getBlockState(new BlockPos(0,-58,6)).isAir();
            case "Mcover" -> pos.getZ()==8;
            case "MT7" -> !Minecraft.getInstance().level.getBlockState(new BlockPos(0,-58,6)).isAir();
            case "W08_door" -> !Minecraft.getInstance().level.getBlockState(new BlockPos(0,-56,30)).isAir();
            default -> false;
        };
    }

    public static void decision(long number,Object key,BlockPos pos,boolean suspended,boolean focus,boolean moving,boolean ready) {
        if(!Probe.live)return;
        frame=number;
        boolean hidden=blocked(pos);
        MirrorSamples.window(number,key,hidden,ready,suspended);
        if (hidden) {
            lastBlocked.put(key,number);
            opened.remove(key);
            openedTime.remove(key);
        } else if (lastBlocked.getOrDefault(key,-2L)==number-1) {
            opened.put(key,number);
            openedTime.put(key,System.nanoTime());
            add("reveal");
            if(!ready || suspended)add("badReveal");
        }
        add("candidates");
        if(focus)add(hidden?"focusWall":"focusOpen");
        if(moving)add("moving");
        if(suspended){
            add("suspended");
            if(!hidden)add("otherSuspended");
            lastHidden.put(key,number);
            recovering.remove(key);
        } else {
            add("scheduled");
            if(lastHidden.getOrDefault(key,-2L)==number-1){
                recovering.put(key,number);
                add("resume");
                if(!ready)add("resumeEmpty");
            }
        }
        if(!hidden && !ready)add("noCache");
    }

    public static void capture(int depth,BlockPos pos) {
        if(Probe.live)add(depth==0?(blocked(pos)?"wallCapture":"openCapture"):"recursive");
    }

    public static void draw(Object key,BlockPos pos,long updated,long stamp) {
        if(!Probe.live)return;
        long time=System.nanoTime();
        if(updated==frame && recovering.containsKey(key))recoveryFrames.add(frame-recovering.remove(key));
        if(blocked(pos))return;
        ages.add(time-stamp);
        if(updated==frame){
            if(opened.containsKey(key)) {
                revealFrames.add(frame-opened.remove(key));
                revealNs.add(time-openedTime.remove(key));
            }
            Long last=lastPublished.put(key,time);
            if(last!=null)visibleIntervals.add(time-last);
            add("publishedOpen");
        }
    }
}
