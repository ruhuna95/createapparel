package com.rexhub.createapparel.citizen.population;

import com.rexhub.createapparel.client.garment.CitizenMaterials;
import com.rexhub.createapparel.client.garment.RuntimeGarmentTextureCache;
import com.rexhub.createapparel.client.renderer.MannequinGeometry;
import com.rexhub.createapparel.perf.BatchTrace;

import java.util.*;

final class Stability {
    private static final List<Map<String,Number>> samples=new ArrayList<>();
    private static long previous;
    private static int count;

    private static Object field(Class<?> type,String name) throws ReflectiveOperationException {
        var f=type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    static void sample(long now) {
        if (Baseline.frames.size()==1) {
            samples.clear();
            previous=Baseline.start;
            count=0;
        }
        if (now-previous<30_000_000_000L) return;
        try {
            var shapes=(List<?>)field(MannequinGeometry.class,"SHAPES");
            var live=(Map<?,?>)field(CitizenMaterials.class,"LIVE");
            int textures=RuntimeGarmentTextureCache.size();
            if (live.size()>225 || shapes.size()>32) throw new IllegalStateException("Display cache capacity");
            samples.add(Map.of("seconds",(now-Baseline.start)/1e9,"frames",Baseline.frames.size(),
                    "fps",(Baseline.frames.size()-count)*1e9/(now-previous),"heap",Baseline.used(),
                    "availableKiB",BatchTrace.availableKiB(),"textures",textures,"tiles",live.size(),
                    "shapes",shapes.size(),"gcCount",Baseline.gc.size()));
            count=Baseline.frames.size();
            previous=now;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static void finish(Map<String,Object> result) {
        result.put("stability",List.copyOf(samples));
        samples.clear();
    }
}
