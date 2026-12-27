package com.rexhub.createapparel.perf;

import net.minecraft.core.BlockPos;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

import java.util.*;

public final class MirrorSamples {
    private record Pending(int id, String key) {}
    private static final Queue<Pending> waiting = new ArrayDeque<>();
    private static final Map<String,Integer> values = new TreeMap<>();
    private static final Map<Object, Long> first = new HashMap<>();
    private static Pending active;
    private static final Map<Object,Long> hiddenStart = new HashMap<>();

    public static void begin(int depth, BlockPos pos) {
        if (!Probe.live) return;
        String key = switch (MirrorProbe.scene) {
            case "Mside" -> depth > 0 && pos.getZ() == 8 ? "recursive" : null;
            case "Mcart","Mship" -> depth == 0 ? "fixed" : null;
            default -> null;
        };
        if (key == null) return;
        while (!waiting.isEmpty()) {
            var item = waiting.peek();
            if (GL15.glGetQueryObjecti(item.id, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) break;
            boolean passed = GL15.glGetQueryObjecti(item.id, GL15.GL_QUERY_RESULT) != 0;
            values.merge(item.key+(passed ? "Visible" : "Hidden"),1,Integer::sum);
            GL15.glDeleteQueries(waiting.remove().id);
        }
        if (waiting.size() == 32 || GL15.glGetQueryi(GL33.GL_ANY_SAMPLES_PASSED, GL15.GL_CURRENT_QUERY) != 0) return;
        active = new Pending(GL15.glGenQueries(),key);
        GL15.glBeginQuery(GL33.GL_ANY_SAMPLES_PASSED,active.id);
    }

    public static void end() {
        if (active == null) return;
        GL15.glEndQuery(GL33.GL_ANY_SAMPLES_PASSED);
        waiting.add(active);
        active=null;
    }

    public static void window(long frame, Object key, boolean hidden, boolean ready, boolean suspended) {
        if (!MirrorProbe.scene.equals("Mbusy") && !MirrorProbe.scene.equals("Mlong") && !MirrorProbe.scene.equals("Mhold")) return;
        if (suspended) {
            hiddenStart.putIfAbsent(key,frame);
            values.merge("continuous",(int)(frame-hiddenStart.get(key)+1),Math::max);
        } else hiddenStart.remove(key);
        if (hidden) first.putIfAbsent(key,frame);
        else if (first.containsKey(key)) {
            int frames=(int)(frame-first.remove(key));
            values.merge("longestClosed",frames,Math::max);
            if(frames>120)values.merge(ready?"longReady":"longEmpty",1,Integer::sum);
        }
    }

    public static void finish(Map<String,Object> out) {
        while(!waiting.isEmpty())GL15.glDeleteQueries(waiting.remove().id);
        first.clear();
        hiddenStart.clear();
        if (!values.isEmpty()) out.put("mirrorSamples",new TreeMap<>(values));
        values.clear();
    }
}
