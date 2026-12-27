package com.rexhub.createapparel.perf;

import com.rexhub.createapparel.client.garment.*;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import org.lwjgl.opengl.*;
import java.util.*;

public final class Trace {
    private static final Map<String,long[]> values=new TreeMap<>();
    private static final Map<String,long[]> timers=new TreeMap<>();
    private static final long[] starts=new long[64], child=new long[64];
    private static final long[][] labels=new long[64][];
    private static final Map<Object,Long> last=new IdentityHashMap<>();
    private static final List<Long> intervals=new ArrayList<>();
    private static final List<Object> areas=new ArrayList<>();
    private static int depth,frame,batch,reflection;
    private static Object buffer, mirrorBuffer;
    private static Thread render;
    private static boolean gpu;
    private static boolean on(){return Probe.live && Thread.currentThread()==render;}

    public static void start(){
        render=Thread.currentThread(); depth=0; frame=0; batch=0; reflection=0;
        values.clear(); timers.clear(); last.clear(); intervals.clear(); areas.clear();
        previous.clear(); matches.clear(); shared.clear(); meshes.clear(); views.clear();
        gpu=GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_timer_query;
    }
    public static void next(){
        frame++; views.clear(); shared.clear(); buffer=mirrorBuffer=null; mainConsumer=mirrorConsumer=null;
        drain(false);
    }
    public static void end(Map<String,Object> out){
        drain(true);
        for(var map:previous.values()) for(var item:map.entrySet()) close(item.getKey(),item.getValue());
        out.put("count",values); out.put("timers",timers); out.put("match",matches);
        out.put("gpuTimestamp",gpu); out.put("publicationNs",intervals); out.put("areas",areas);
        out.put("distinctMeshes",meshes.size());
        out.put("flexCache", retained());
        render=null;
    }
    public static void add(String key,long n){
        if(on()) values.computeIfAbsent(key,k->new long[1])[0]+=n;
    }
    private static final String[] scopes=new String[64];
    public static void enter(String name){
        if(!on()) return;
        scopes[depth]=name;
        String label=reflection==0?name:"reflection."+name;
        labels[depth]=timers.computeIfAbsent(label,k->new long[3]);
        child[depth]=0; starts[depth++]=System.nanoTime();
    }
    public static long exit(){
        if(!on()) return 0;
        long ns=System.nanoTime()-starts[--depth];
        BatchTrace.timing(scopes[depth],ns);
        long[] t=labels[depth]; t[0]++; t[1]+=ns; t[2]+=ns-child[depth];
        if(depth>0) child[depth-1]+=ns;
        return ns;
    }
    public static void flexPart(boolean hit, int corners, int unique) {
        if (reflection == 0) {
            add(hit ? "flexMainHit" : "flexMainMiss", 1);
            add("flexMainCorners", corners);
            add("flexMainUnique", unique);
        } else {
            add(hit ? "flexMirrorHit" : "flexMirrorMiss", 1);
            add("flexMirrorCorners", corners);
            add("flexMirrorUnique", unique);
        }
    }

    private static Map<String,Long> retained() {
        try {
            var type = FlexibleGeometryCache.class;
            var owners = type.getDeclaredField("OWNERS");
            var meshes = type.getDeclaredField("MESHES");
            var size = type.getDeclaredField("size");
            var floats = type.getDeclaredField("floats");
            for (var field : List.of(owners, meshes, size, floats)) field.setAccessible(true);
            var items = (Map<?,?>) owners.get(null);
            long parts = 0, bytes = 0;
            for (var item : items.values()) {
                parts += size.getInt(item);
                bytes += 4L * floats.getInt(item);
            }
            var layouts = (Map<?,?>) meshes.get(null);
            long indices = 0, positions = 0, uvBytes = 0;
            for (var layout : layouts.values()) {
                var index = layout.getClass().getDeclaredField("indices");
                var points = layout.getClass().getDeclaredField("positions");
                index.setAccessible(true);
                points.setAccessible(true);
                for (var f : layout.getClass().getDeclaredFields()) if (f.getName().equals("uv")) {
                    f.setAccessible(true);
                    uvBytes += 4L * ((float[]) f.get(layout)).length;
                }
                indices += ((int[]) index.get(layout)).length;
                positions += ((Object[]) points.get(layout)).length;
            }
            return Map.of("owners", (long) items.size(), "parts", parts, "floatBytes", bytes,
                    "meshes", (long) layouts.size(), "indexBytes", indices * 4, "positions", positions, "uvBytes", uvBytes);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int sequence;
    public static boolean sampleFlex(){return on() && ++sequence%127==0;}
    public static void flex(long start,long normal,long submit,long end){
        add("flexSamples",1); add("shiftNs",normal-start);
        add("faceNs",submit-normal); add("vertexNs",end-submit);
        if(inCitizen && sameLower) add("reuseShiftNs",normal-start);
    }
    private static Object mainConsumer, mirrorConsumer;
    public static void view(String name, long count) {
        if (on()) add(reflection == 0 ? name : "reflection." + name, count);
    }
    public static void consumer(Object next) {
        if (!on()) return;
        if ((reflection == 0 ? mainConsumer : mirrorConsumer) != next) view("consumerChanges", 1);
        if (reflection == 0) mainConsumer = next;
        else mirrorConsumer = next;
        view(next.getClass() == com.mojang.blaze3d.vertex.BufferBuilder.class ? "builder" : "special", 1);
    }
    private static boolean changed;
    public static void beginBuffer() { enter(changed ? "bufferSwitch" : "bufferSame"); }
    public static void buffer(Object next){
        if(on()){
            view("requests",1);
            changed = (reflection == 0 ? buffer : mirrorBuffer) != next;
            if(changed) view("typeChanges",1);
            if (reflection == 0) buffer=next;
            else mirrorBuffer=next;
        }
    }

    private record Joint(float x,float y,float z,float a,float b,float c,float sx,float sy,float sz,PartBend bend){}
    private record Lower(Joint body,Joint left,Joint right,boolean riding,boolean crouching){}
    private record Upper(Joint body,Joint left,Joint right){}
    private record Pose(Joint head,Upper upper,Lower lower){}
    private record Outfit(long generation,Object arm,Object chest,List<Object> parts){}
    private record Input(Outfit outfit,Pose pose,List<Object> mesh,int lod,float partial){}
    private record Key(Object model,Object pose,Object mesh){}
    private record Seen(Object key,int run){}
    private static final Map<Integer,Map<String,Seen>> previous=new HashMap<>();
    private static final Map<Integer,Input[]> views=new HashMap<>();
    private static final Set<Key> shared=new HashSet<>();
    private static final Set<Object> meshes=Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<String,long[]> matches=new TreeMap<>();
    private static int current;
    private static boolean sameLower,shareView,inCitizen;
    private static final GarmentSlot[] slots=GarmentSlot.values();
    private static Joint joint(ModelPart p,HumanoidRenderPose pose){
        return new Joint(p.x,p.y,p.z,p.xRot,p.yRot,p.zRot,p.xScale,p.yScale,p.zScale,pose.bend(p));
    }
    private static void close(String group,Seen seen){
        if(seen.run==0) return;
        long[] v=matches.get(group);
        v[2]++; v[3]=Math.max(v[3],seen.run);
    }
    private static boolean compare(String group,Object key){
        var map=previous.computeIfAbsent(current,k->new HashMap<>());
        var v=matches.computeIfAbsent(group,k->new long[4]);
        var old=map.get(group);
        boolean hit=old!=null && old.key.equals(key);
        if(old!=null){
            v[0]++;
            if(hit) v[1]++;
            else close(group,old);
        }
        map.put(group,new Seen(key,hit?old.run+1:0));
        return hit;
    }
    public static void pose(HumanoidModel<?> m,int id,float partial,int lod,boolean mirror,long generation,
                            LoadoutRenderSnapshot snapshot,ApparelRenderFrame f){
        if(!on()) return;
        enter("key");
        current=id; inCitizen=true; sameLower=false; shareView=false;
        var p=f.pose();
        var body=joint(m.body,p);
        var lower=new Lower(body,joint(m.leftLeg,p),joint(m.rightLeg,p),m.riding,m.crouching);
        var upper=new Upper(body,joint(m.leftArm,p),joint(m.rightArm,p));
        var pose=new Pose(joint(m.head,p),upper,lower);
        var models=new ArrayList<Object>(); var mesh=new ArrayList<Object>();
        for(var slot:slots){
            var g=f.garment(slot).orElse(null);
            if(g==null) continue;
            models.add(slot);
            for(var part:g.parts()){
                models.add(part.model().id()); models.add(part.semanticName());
                var envelope=f.envelope(part.model()).orElse(null);
                if(envelope!=null){
                    mesh.add(envelope.mesh()); meshes.add(envelope.mesh());
                }
            }
        }
        var outfit=new Outfit(generation,snapshot.armProfile(),snapshot.chestProfile(),models);
        var input=new Input(outfit,pose,mesh,lod,partial);
        var perView=views.computeIfAbsent(id,k->new Input[2]);
        if(!mirror){
            compare("body",body); compare("head",pose.head); compare("left",lower.left); compare("right",lower.right);
            compare("upper",upper); compare("lowerPose",lower); compare("pose",pose);
            compare("equipment",outfit); compare("mesh",mesh);
            compare("whole",new Key(outfit,pose,mesh));
            sameLower=compare("lower",new Key(outfit,lower,mesh));
            if(!mesh.isEmpty()) compare("withEnvelope",new Key(outfit,lower,mesh));
            if(!shared.add(new Key(outfit,pose,mesh))) add("sameFrameOtherEntity",1);
            for(var slot:slots){
                var g=f.garment(slot).orElse(null);
                if(g==null) continue;
                compare("garment."+slot,new Key(outfit,pose,mesh));
                int i=0;
                for(var part:g.parts()){
                    var env=f.envelope(part.model()).orElse(null);
                    var k=new Key(outfit,env==null?pose:lower,mesh);
                    compare("part."+slot+"."+i,k);
                    if(env!=null) compare("envelope."+slot+"."+i,k);
                    i++;
                }
            }
            perView[0]=input;
        } else {
            for(int i=0;i<2;i++){
                var old=perView[i];
                if(old==null) continue;
                String a=i==0?"mainMirror":"multiple";
                add(a,1);
                if(old.lod==lod) add(a+"Lod",1);
                if(old.partial==partial) add(a+"Time",1);
                if(old.pose.equals(pose)) add(a+"Pose",1);
                if(old.mesh.equals(mesh)){
                    add(a+"Mesh",1);
                    if(old.outfit.equals(outfit)&&old.pose.lower.equals(lower)){
                        add(a+"ShareLower",1); shareView=true;
                    }
                }
            }
            perView[1]=input;
        }
        exit();
    }
    public static void finish(){inCitizen=false;}
    public static void deformed(long ns,int positions,int quads){
        if(!on()) return;
        add("localBytes",12L*positions+16L*quads);
        if(inCitizen && sameLower) add("sameLowerNs",ns);
        if(inCitizen && shareView) add("sharedViewNs",ns);
    }

    public static void candidates(int d,int submitted,int clusters,int candidates,long pixels){
        if(!on()||d!=0) return;
        add("surfaces",submitted); add("clusters",clusters); add("candidates",candidates);
        add("fboPixels",pixels);
    }
    public static boolean sampleArea(){return on() && frame%60==0 && areas.size()<128;}
    public static void boxes(List<double[]> boxes,double[] bounds){areas.add(List.of(frame,boxes,bounds));}
    public static void publish(Object cache){
        if(!on()) return;
        long t=System.nanoTime();
        Long prev=last.put(cache,t);
        if(prev!=null) intervals.add(t-prev);
        add("published",1);
    }
    public static void batchStart(){batch=frame;}
    public static void batchDone(){add("batches",1);add("batchFrames",frame-batch+1);}

    private record Pair(int first,int second,int depth){}
    private static final Queue<Pair> pending=new ArrayDeque<>();
    private static Pair active,world;
    public static void worldStart(){
        if(on()&&gpu&&pending.size()<128 && world==null){
            world=new Pair(GL15.glGenQueries(),GL15.glGenQueries(),0);
            GL33.glQueryCounter(world.first,GL33.GL_TIMESTAMP);
        }
    }
    public static void worldEnd(){
        if(world!=null){
            GL33.glQueryCounter(world.second,GL33.GL_TIMESTAMP);
            pending.add(world); world=null;
        }
    }
    public static void gpuStart(int d,int w,int h,int[] scissor){
        if(!on()) return;
        reflection=d;
        add("pass"+d,1); add("pixels"+d,(long)w*h); add("scissor"+d,(long)scissor[2]*scissor[3]);
        if(gpu && pending.size()<128){
            active=new Pair(GL15.glGenQueries(),GL15.glGenQueries(),d);
            GL33.glQueryCounter(active.first,GL33.GL_TIMESTAMP);
        }
        enter("renderLevel");
    }
    public static void gpuEnd(){
        if(!on()) return;
        exit();
        if(active!=null){
            GL33.glQueryCounter(active.second,GL33.GL_TIMESTAMP);
            pending.add(active); active=null;
        }
        reflection=0;
    }
    private static void drain(boolean end){
        while(!pending.isEmpty()){
            var q=pending.peek();
            if(GL15.glGetQueryObjecti(q.second,GL15.GL_QUERY_RESULT_AVAILABLE)!=0 &&
                    GL15.glGetQueryObjecti(q.first,GL15.GL_QUERY_RESULT_AVAILABLE)!=0){
                long ns=GL33.glGetQueryObjectui64(q.second,GL15.GL_QUERY_RESULT)-GL33.glGetQueryObjectui64(q.first,GL15.GL_QUERY_RESULT);
                add("gpuNs"+q.depth,ns); add("queries"+q.depth,1);
            } else if(!end) break;
            else add("pending",1);
            GL15.glDeleteQueries(q.first); GL15.glDeleteQueries(q.second); pending.remove();
        }
    }
}
