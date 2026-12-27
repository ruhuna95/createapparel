package com.rexhub.createapparel.perf;

import java.lang.management.ManagementFactory;
import java.util.*;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL32;

public final class BatchTrace {
    private static final class Bucket {
        long pageDraws, pageVertices, pageBatchNs, bodyVertices, headVertices, bodyDataNs, headDataNs;
        long bodyDrawNs, headDrawNs, bodyGlCpuNs, headGlCpuNs, pageDataNs, pageDrawNs, pageGlCpuNs;
        long bodyCutout, headCutout, pageRequests;
        long bodyDraws, headDraws, handDraws, bodyBatchNs, headBatchNs, handBatchNs;
        long citizens, ns, requests, switches, requestNs, batches, batchNs, vertices, bytes, uploads, uploadNs;
        long draws, drawNs, binds, dataNs, dataBytes, garments, garmentBatches, garmentDraws, garmentVertices;
        long frameNs, layerNs, cpuNs, glCpuNs, slowCalls, slowNs, body, head, hands;
        void write(Map<String,Long> out, String prefix) {
            for (var f : Bucket.class.getDeclaredFields()) {
                try {out.put(prefix+"."+f.getName(), f.getLong(this));}
                catch (IllegalAccessException e) {throw new IllegalStateException(e);}
            }
        }
    }
    private record Owner(Bucket bucket, int section) {}
    private static final Bucket[] buckets = new Bucket[10];
    private static final Owner[][] owners = new Owner[10][4];
    private static final Map<Object,Owner> pending = new IdentityHashMap<>();
    private static Thread thread;
    private static Owner active, batch;
    private static int index;
    private static Object previous, page;
    private static boolean pageBatch;
    private static final Set<Object> cutouts = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final java.lang.management.ThreadMXBean mx=ManagementFactory.getThreadMXBean();
    private static long cpuStart, callStart;
    private static long cpu, started, request, ended, upload, draw, data;
    private static final boolean enabled = System.getProperty("bench.flex","").startsWith("material_");

    private static long fence, samples, busy;
    public static void frameEnd() {
        if(thread!=Thread.currentThread() || !GL.getCapabilities().OpenGL32)return;
        if(fence!=0) {
            int status=GL32.glClientWaitSync(fence,0,0L);
            if(status==GL32.GL_WAIT_FAILED)throw new IllegalStateException("Fence poll failed");
            if(status==GL32.GL_TIMEOUT_EXPIRED)busy++;
            samples++;
            GL32.glDeleteSync(fence);
        }
        fence=GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE,0);
    }

    public static long availableKiB() {
        return enabled && GL.getCapabilities().GL_NVX_gpu_memory_info ? GL11.glGetInteger(0x9049) : -1;
    }

    public static void start(){
        if (!enabled || !Probe.PROFILE) return;
        for (int i=0;i<10;i++) {
            buckets[i]=new Bucket();
            for (int j=0;j<4;j++) owners[i][j]=new Owner(buckets[i],j);
        }
        active=batch=null; pending.clear(); previous=null;
        page = net.minecraft.client.renderer.RenderType.entityCutoutNoCull(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createapparel","dynamic/citizen_cloth"));
        cutouts.clear();
        thread=Thread.currentThread();
        cpu=mx.isCurrentThreadCpuTimeSupported() ? mx.getCurrentThreadCpuTime() : -1;
    }
    public static void stop(Map<String,Object> out){
        if (thread==null) return;
        if(fence!=0){
            GL32.glDeleteSync(fence);
            out.put("previousFrameBusy",busy);
            out.put("fencePolls",samples);
            fence=busy=samples=0;
        }
        if (cpu>=0) out.put("renderCpuNs",ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime()-cpu);
        var values=new TreeMap<String,Long>();
        for (int i=0;i<10;i++) buckets[i].write(values,i>=8 ? (i==8?"stand":"reflectedStand") : (i>=4?"mirror":"main")+(i%4));
        out.put("materials",values);
        thread=null; pending.clear(); previous=null; active=batch=null;
    }
    public static void begin(int lod, boolean reflection) {
        if (thread!=Thread.currentThread()) return;
        index=lod+(reflection?4:0);
        active=owners[index][0];
        active.bucket.citizens++;
        cpuStart=cpu<0?0:mx.getCurrentThreadCpuTime();
        started=System.nanoTime();
    }
    public static void section(int s){if(active!=null)active=owners[index][s];}
    public static void timing(String label,long ns) {
        if(active==null) return;
        if(label.equals("frame"))active.bucket.frameNs+=ns;
        if(label.equals("layers"))active.bucket.layerNs+=ns;
    }
    public static void finish(){
        if(active!=null){
            active.bucket.ns+=System.nanoTime()-started;
            if(cpu>=0)active.bucket.cpuNs+=mx.getCurrentThreadCpuTime()-cpuStart;
        }
        active=null;
    }
    public static void request(Object type){
        if (thread!=Thread.currentThread()) return;
        if(active!=null) {
            var b=active.bucket;
            b.requests++;
            if(type==page)b.pageRequests++;
            if(active.section<2) {
                if (!cutouts.contains(type) && type.toString().contains("entity_cutout_no_cull")) cutouts.add(type);
                if (cutouts.contains(type)) {
                    if(active.section==0)b.bodyCutout++;
                    else b.headCutout++;
                }
            }
            if(previous!=type)b.switches++;
            switch(active.section) {
                case 0 -> b.body++;
                case 1 -> b.head++;
                case 2 -> b.garments++;
                case 3 -> b.hands++;
            }
            request=System.nanoTime();
        }
        previous=type;
    }
    public static void requested(Object type){
        if (thread!=Thread.currentThread()) return;
        if(active!=null) {
            active.bucket.requestNs+=System.nanoTime()-request;
            pending.put(type,active);
        } else pending.remove(type);
    }
    public static void beginBatch(Object type){
        if (thread!=Thread.currentThread()) return;
        batch=pending.remove(type);
        pageBatch=type==page;
        if(batch!=null) {
            batch.bucket.batches++;
            if(batch.section==2)batch.bucket.garmentBatches++;
            ended=System.nanoTime();
        }
    }
    public static void endBatch(){
        if (batch==null || thread!=Thread.currentThread()) return;
        long duration = System.nanoTime() - ended;
        batch.bucket.batchNs += duration;
        if(pageBatch) batch.bucket.pageBatchNs += duration;
        switch (batch.section) {
            case 0 -> batch.bucket.bodyBatchNs += duration;
            case 1 -> batch.bucket.headBatchNs += duration;
            case 3 -> batch.bucket.handBatchNs += duration;
        }
        batch=null;
    }
    public static void upload(int count,int stride){
        if(batch==null || thread!=Thread.currentThread())return;
        var b=batch.bucket;
        b.uploads++; b.vertices+=count; b.bytes+=(long)count*stride;
        if(pageBatch)b.pageVertices+=count;
        if(batch.section==0)b.bodyVertices+=count;
        if(batch.section==1)b.headVertices+=count;
        if(batch.section==2)b.garmentVertices+=count;
        upload=System.nanoTime();
    }
    public static void uploaded(){if(batch!=null && thread==Thread.currentThread())batch.bucket.uploadNs+=System.nanoTime()-upload;}
    public static void draw(){
        if(batch==null || thread!=Thread.currentThread())return;
        batch.bucket.draws++;
        if(pageBatch)batch.bucket.pageDraws++;
        switch (batch.section) {
            case 0 -> batch.bucket.bodyDraws++;
            case 1 -> batch.bucket.headDraws++;
            case 2 -> batch.bucket.garmentDraws++;
            case 3 -> batch.bucket.handDraws++;
        }
        callStart=cpu<0?0:mx.getCurrentThreadCpuTime();
        draw=System.nanoTime();
    }
    public static void drawn(){if(batch!=null && thread==Thread.currentThread())batch.bucket.drawNs+=elapsed(draw);}
    public static void bind(){if(batch!=null && thread==Thread.currentThread())batch.bucket.binds++;}
    public static void data(int bytes){
        if(batch!=null && thread==Thread.currentThread()){batch.bucket.dataBytes+=bytes;callStart=cpu<0?0:mx.getCurrentThreadCpuTime();data=System.nanoTime();}
    }
    public static void sent(){if(batch!=null && thread==Thread.currentThread())batch.bucket.dataNs+=elapsed(data);}
    private static long elapsed(long begin){
        long delta=System.nanoTime()-begin;
        long elapsedCpu = cpu>=0 ? mx.getCurrentThreadCpuTime()-callStart : 0;
        var b = batch.bucket;
        b.glCpuNs+=elapsedCpu;
        if(batch.section==0) { b.bodyGlCpuNs+=elapsedCpu; if(begin==draw)b.bodyDrawNs+=delta; else b.bodyDataNs+=delta; }
        if(batch.section==1) { b.headGlCpuNs+=elapsedCpu; if(begin==draw)b.headDrawNs+=delta; else b.headDataNs+=delta; }
        if(pageBatch) { b.pageGlCpuNs+=elapsedCpu; if(begin==draw)b.pageDrawNs+=delta; else b.pageDataNs+=delta; }
        if(delta>250_000){batch.bucket.slowCalls++;batch.bucket.slowNs+=delta;}
        return delta;
    }
}
