package com.rexhub.createapparel.perf;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import java.util.*;

public final class IdenticalCloth implements MultiBufferSource {
    private record Image(DynamicTexture texture, int group) {}
    private static final Map<ResourceLocation,Image> images=new HashMap<>();
    private static int nextGroup;
    public static boolean bypass;
    private final MultiBufferSource source;
    private Image selected, bound;
    private ResourceLocation id;
    private VertexConsumer stream;

    private IdenticalCloth(MultiBufferSource source) { this.source=source; }
    public static MultiBufferSource wrap(MultiBufferSource source) {
        return !bypass && source.getClass()==BufferSource.class && !ModList.get().isLoaded("oculus") && !ModList.get().isLoaded("iris")
                ? new IdenticalCloth(source) : source;
    }
    public static void register(ResourceLocation id, DynamicTexture texture) {
        var a=texture.getPixels();
        if(a==null || a.getWidth()>64 || a.getHeight()>64 || images.size()>=256)return;
        candidates: for(var image:images.values()) {
            var b=image.texture.getPixels();
            if(b==null || a.getWidth()!=b.getWidth() || a.getHeight()!=b.getHeight()) continue;
            for(int y=0;y<a.getHeight();y++) for(int x=0;x<a.getWidth();x++)
                if(a.getPixelRGBA(x,y)!=b.getPixelRGBA(x,y))continue candidates;
            images.put(id,new Image(texture,image.group));
            return;
        }
        images.put(id,new Image(texture,++nextGroup));
    }
    public static void release(ResourceLocation id) { images.remove(id); }
    public static void clear() { images.clear(); nextGroup=0; }
    public void select(ResourceLocation id,boolean translucent) {
        this.id=id;
        selected=translucent?null:images.get(id);
        if(selected!=null && Minecraft.getInstance().getTextureManager().getTexture(id)!=selected.texture) selected=null;
    }
    public VertexConsumer getBuffer(RenderType type) {
        if(selected!=null && type==RenderType.entityCutoutNoCull(id)) {
            Trace.add("exactEligible",1);
            if(bound!=null && bound.group==selected.group && stream.getClass()==BufferBuilder.class) {
                Trace.add(bound==selected?"sameId":"equalPixels",1);
                return stream;
            }
            bound=selected;
        } else bound=null;
        return stream=source.getBuffer(type);
    }
}
