package com.rexhub.createapparel.perf;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rexhub.createapparel.client.citizen.CitizenHairStyle;
import com.rexhub.createapparel.client.garment.*;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.*;
import com.rexhub.createapparel.client.model.CitizenModel;
import com.rexhub.createapparel.entity.CitizenAppearance;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

public final class FarSuit {
    private record Job(LoadoutRenderSnapshot source, CitizenAppearance look, CitizenHairStyle hair) {}
    private record Tile(ResourceLocation id, boolean skirt) {}
    private static final Map<LoadoutRenderSnapshot, Tile> ready = new LinkedHashMap<>(512, .75f, true);
    private static final Map<LoadoutRenderSnapshot, Job> queue = new LinkedHashMap<>();
    private static final Set<LoadoutRenderSnapshot> visible = Collections.newSetFromMap(new IdentityHashMap<>());
    private static long baked, cost, fallbacks, hits, cold, coldCost, coldMiss;
    private static int next;
    private static final int LIMIT=512;
    private static final int W=128, H=64;
    private static final ModelPart.Cube HEAD = cube(0,0), HAT = cube(16,.25f);

    private static ModelPart.Cube cube(int offset,float grow) {
        return new ModelPart.Cube(0,offset,-4,-8,-4,8,8,8,grow,grow,grow,false,W,H,EnumSet.allOf(Direction.class));
    }

    public static void start(){
        cold=baked; coldCost=cost; coldMiss=fallbacks;
        hits=baked=cost=fallbacks=0;
    }

    public static void end(Map<String,Object> result){
        result.put("far", Map.of("warmup",cold,"warmupNs",coldCost,"warmupFallback",coldMiss,
                "tiles", ready.size(),"baked",baked,"bakeNs",cost,"fallback",fallbacks,"hits",hits));
        hits=baked=cost=fallbacks=0;
    }

    public static void clear(){
        ready.values().forEach(t->Minecraft.getInstance().getTextureManager().release(t.id));
        ready.clear();
        queue.clear();
        visible.clear();
        next=0;
    }

    public static boolean render(LoadoutRenderSnapshot source, CitizenAppearance look, CitizenHairStyle hair,
                                 CitizenModel model, PoseStack pose, MultiBufferSource buffers,int light,int overlay) {
        if(buffers.getClass()!=MultiBufferSource.BufferSource.class)return false;
        Tile tile=ready.get(source);
        if(tile==null){
            fallbacks++;
            if(queue.size()<6 && !queue.containsKey(source) && accepts(source))
                queue.put(source,new Job(source,look,hair));
            return false;
        }
        visible.add(source);
        hits++;
        var vertices=buffers.getBuffer(RenderType.entityCutoutNoCull(tile.id));
        pose.pushPose();
        model.head.translateAndRotate(pose);
        HEAD.compile(pose.last(),vertices,light,overlay,1,1,1,1);
        if(hair.hatPolicy().showHat(false))HAT.compile(pose.last(),vertices,light,overlay,1,1,1,1);
        pose.popPose();
        for(int i=0;i<(tile.skirt?6:5);i++){
            var bone=switch(i){
                case 1 -> model.rightArm;
                case 2 -> model.leftArm;
                case 3 -> model.rightLeg;
                case 4 -> model.leftLeg;
                default -> model.body;
            };
            pose.pushPose();
            bone.translateAndRotate(pose);
            pose.translate(-bone.x/16,-bone.y/16,-bone.z/16);
            BOX[i].emit(i,pose.last(),vertices,light,overlay);
            pose.popPose();
        }
        return true;
    }

    private static boolean accepts(LoadoutRenderSnapshot source){
        for(var slot:ResolvedApparelState.RENDER_ORDER){
            var g=source.garment(slot).orElse(null);
            if(g==null)continue;
            if(slot==GarmentSlot.HEAD||slot==GarmentSlot.FACE||slot==GarmentSlot.BACK)return false;
            for(var p:g.parts())if(p.model().translucent()||p.semanticName().equals("hood_up"))return false;
        }
        return true;
    }

    public static void finishFrame(){
        long start=System.nanoTime();
        for(var job:queue.values()){
            var manager=Minecraft.getInstance().getTextureManager();
            ResourceLocation id;
            if(ready.size()==LIMIT){
                var it=ready.entrySet().iterator();
                var victim=it.next();
                if(visible.contains(victim.getKey()))break;
                id=victim.getValue().id;
                it.remove();
                manager.release(id);
            }else id=ResourceLocation.fromNamespaceAndPath("createapparel","dynamic/bench_far/"+next++);
            var image=new NativeImage(W,H,true);
            boolean skirt=paint(image,job);
            manager.register(id,new DynamicTexture(image));
            ready.put(job.source,new Tile(id,skirt));
            baked++;
            if(System.nanoTime()-start>2_000_000) break;
        }
        if(!queue.isEmpty())cost+=System.nanoTime()-start;
        visible.clear();
        queue.clear();
    }

    private static NativeImage pixels(ResourceLocation id){
        return Objects.requireNonNull(((DynamicTexture)Minecraft.getInstance().getTextureManager().getTexture(id)).getPixels());
    }

    private static boolean paint(NativeImage out,Job job){
        var head=pixels(CitizenTextureCache.get(job.look,job.hair));
        for(int y=0;y<32;y++)for(int x=0;x<64;x++)out.setPixelRGBA(x,y,head.getPixelRGBA(x,y));
        int rgb=job.look.skinTone().tintRgb();
        int skin=0xff000000|(rgb&255)<<16|rgb&0xff00|(rgb>>16)&255;
        for(int i=0;i<5;i++)out.fillRect(tx(i),ty(i),60,14,skin);
        boolean skirt=false;
        for(var slot:ResolvedApparelState.RENDER_ORDER){
            var g=job.source.garment(slot).orElse(null);
            if(g==null)continue;
            for(var part:g.parts()){
                var texture=pixels(job.source.texture(part));
                for(var element:part.model().elements()){
                    int side=element.from().x()+element.to().x()<0?0:1;
                    int i=FirstPersonApparelState.isGarmentArm(part.semanticName())?1+side:
                            part.semanticName().contains("leg")?3+side:0;
                    for(var face:element.bakedFaces()){
                        Point[] points=new Point[4];
                        for(int n=0;n<4;n++){
                            var v=face.vertices().get(n);
                            var p=FlatGarmentGeometry.rotate(new Vec3(v.x(),v.y(),v.z()),element.rotation());
                            points[n]=new Point(new float[]{p.x(),24-p.y(),p.z()},v.u(),v.v());
                        }
                        BOX[i].paint(i,out,texture,points);
                        if(i==0 && part.model().legEnvelope().isPresent()){
                            BOX[5].paint(5,out,texture,points);
                            skirt=true;
                        }
                    }
                }
            }
        }
        return skirt;
    }

    private static int tx(int i){return (i==0||i==1||i==3||i==5)?64:0;}
    private static int ty(int i){return (i<2?i:1+i/2)*16;}
    private static final Box[] BOX={
            box(0,6,0,8.6f,12.4f,4.8f), box(-6,6,0,4.2f,12,4.2f),box(6,6,0,4.2f,12,4.2f),
            box(-2,18,0,4,12,4.2f), box(2,18,0,4,12,4.2f),box(0,15,0,10,8,6)
    };
    private static Box box(float x,float y,float z,float w,float h,float d){
        return new Box(new float[]{x-w/2,y-h/2,z-d/2},new float[]{w,h,d});
    }
    private record Point(float[] xyz,float u,float v){}
    private record Box(float[] min,float[] size){
        void emit(int index,PoseStack.Pose pose,VertexConsumer vertices,int light,int overlay){
            for(int f=0;f<6;f++){
                int k=f/2, a=k==0?2:0;
                int sign=(f%2)*2-1;
                for(int n=0;n<4;n++){
                    int u=n==1||n==2?1:0, v=n>=2?1:0;
                    if((k==2)!=(sign>0))u=1-u;
                    float x=min[0]+size[0]*(k==0?f%2:u);
                    float y=min[1]+size[1]*(k==1?f%2:v);
                    float z=min[2]+size[2]*(k==2?f%2:a==2?u:v);
                    vertices.vertex(pose.pose(),x/16,y/16,z/16).color(255,255,255,255)
                            .uv((tx(index)+f*10+1+8*u)/(float)W,(ty(index)+1+12*v)/(float)H)
                            .overlayCoords(overlay).uv2(light).normal(pose.normal(),k==0?sign:0,k==1?sign:0,k==2?sign:0).endVertex();
                }
            }
        }
        void paint(int index,NativeImage out,NativeImage src,Point[] p){
            int axis=0;
            float span=Float.POSITIVE_INFINITY;
            for(int k=0;k<3;k++){
                float s=Math.abs(p[0].xyz[k]-p[1].xyz[k])+Math.abs(p[0].xyz[k]-p[3].xyz[k]);
                if(s<span){span=s;axis=k;}
            }
            int a=axis==0?2:0,b=3-axis-a;
            int f=2*axis+(p[0].xyz[axis]>min[axis]+size[axis]/2?1:0);
            float ax=p[1].xyz[a]-p[0].xyz[a],ay=p[1].xyz[b]-p[0].xyz[b];
            float bx=p[3].xyz[a]-p[0].xyz[a],by=p[3].xyz[b]-p[0].xyz[b];
            float det=ax*by-ay*bx;
            if(Math.abs(det)<.001f)return;
            for(int y=0;y<12;y++)for(int x=0;x<8;x++){
                float dx=min[a]+size[a]*(x+.5f)/8-p[0].xyz[a],dy=min[b]+size[b]*(y+.5f)/12-p[0].xyz[b];
                float u=(dx*by-dy*bx)/det,v=(dy*ax-dx*ay)/det;
                if(u<0||u>1||v<0||v>1)continue;
                int s=(int)(p[0].u+u*(p[1].u-p[0].u)+v*(p[3].u-p[0].u));
                int t=(int)(p[0].v+u*(p[1].v-p[0].v)+v*(p[3].v-p[0].v));
                int color=src.getPixelRGBA(Math.floorMod(s,src.getWidth()),Math.floorMod(t,src.getHeight()));
                if((color>>>24)>127)out.setPixelRGBA(tx(index)+f*10+1+x,ty(index)+1+y,color);
            }
        }
    }
}
