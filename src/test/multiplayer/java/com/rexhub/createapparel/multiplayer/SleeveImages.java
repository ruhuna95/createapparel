package com.rexhub.createapparel.multiplayer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.client.renderer.MannequinGeometry;
import com.rexhub.createapparel.entity.Mannequin;
import com.rexhub.createapparel.garment.GarmentSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.UUID;

final class SleeveImages {
    private static int warmed;
    private static int[] normal;
    private static ItemStack shirt;

    static boolean check(Minecraft mc, UUID id, int stage) throws Exception {
        for(var entity:mc.level.entitiesForRendering()) {
            if(!(entity instanceof Mannequin stand) || !stand.getUUID().equals(id)) continue;
            if(mc.gameRenderer.getMainCamera().getPosition().distanceTo(stand.position())<12) return false;
            var loadout=stand.mannequinState().loadout();
            String expected=stage==42?"rolled":"normal";
            MultiplayerProbe.require(loadout.styleState(GarmentSlot.TOP).styles().getOrDefault("sleeves","normal")
                    .equals(expected),"Remote sleeve "+stage);
            if(stage==41) shirt=loadout.getStack(GarmentSlot.TOP).copy();
            MultiplayerProbe.require(ItemStack.matches(shirt,loadout.getStack(GarmentSlot.TOP)),"Shirt changed");
            var pixels=render(mc,stand,stage);
            if(warmed!=stage) {
                warmed=stage;
                return false;
            }
            if(stage==41) normal=pixels;
            int changed=0;
            for(int i=0;i<pixels.length;i++) if(pixels[i]!=normal[i]) changed++;
            MultiplayerProbe.require(stage==42 ? changed>0 : changed==0,"Sleeve pixel delta "+changed);
            com.mojang.logging.LogUtils.getLogger().info("REMOTE_SLEEVES stage={} style={} changed={}",stage,expected,changed);
            return true;
        }
        return false;
    }

    private static int[] render(Minecraft mc,Mannequin stand,int stage) throws Exception {
        var target=new TextureTarget(256,320,true,Minecraft.ON_OSX);
        var projection=new Matrix4f(RenderSystem.getProjectionMatrix());
        var view=RenderSystem.getModelViewStack();
        view.pushMatrix();
        try {
            view.identity();
            view.translate(0,0,-2000);
            RenderSystem.applyModelViewMatrix();
            mc.gameRenderer.resetProjectionMatrix(new Matrix4f().setOrtho(0,256,320,0,1000,3000));
            target.setClearColor(.12F,.15F,.18F,1);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            var pose=new PoseStack();
            pose.translate(128,280,0);
            pose.scale(110,-110,110);
            var buffers=mc.renderBuffers().bufferSource();
            var renderer=mc.getEntityRenderDispatcher().getRenderer(stand);
            renderer.render(stand,0,.6F,pose,buffers,LightTexture.FULL_BRIGHT);
            buffers.endBatch();
            var snapshots=renderer.getClass().getDeclaredField("snapshots");
            snapshots.setAccessible(true);
            var cached=((Map<?,?>)snapshots.get(renderer)).get(stand);
            var source=cached.getClass().getDeclaredField("snapshot");
            source.setAccessible(true);
            var recent=MannequinGeometry.class.getDeclaredField("RECENT");
            recent.setAccessible(true);
            var shape=((Map<?,?>)recent.get(null)).get(source.get(cached));
            var geometry=shape.getClass().getDeclaredField("geometry");
            geometry.setAccessible(true);
            MultiplayerProbe.require(geometry.get(shape)!=null,"Remote layered geometry");
            try(var image=Screenshot.takeScreenshot(target)) {
                var pixels=new int[256*320];
                for(int i=0;i<pixels.length;i++) pixels[i]=image.getPixelRGBA(i%256,i/256);
                if(warmed==stage) image.writeToFile(MultiplayerProbe.ROOT.resolve("B-sleeves-"+stage+".png"));
                return pixels;
            }
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            mc.gameRenderer.resetProjectionMatrix(projection);
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }
}
