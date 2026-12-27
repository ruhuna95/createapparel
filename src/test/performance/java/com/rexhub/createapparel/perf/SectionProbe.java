package com.rexhub.createapparel.perf;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class SectionProbe {
    private static final ConcurrentLinkedQueue<Long> TIMES = new ConcurrentLinkedQueue<>();
    private static volatile boolean measuring;

    public static void start() {
        TIMES.clear();
        measuring = true;
    }

    public static void stop() { measuring = false; }
    public static List<Long> times() { return List.copyOf(TIMES); }
    public static long begin() { return measuring ? System.nanoTime() : 0; }
    public static void end(long start) {
        if (start != 0 && measuring) TIMES.add(System.nanoTime() - start);
    }
}
