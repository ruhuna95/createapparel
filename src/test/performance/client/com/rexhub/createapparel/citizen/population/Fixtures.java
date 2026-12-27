package com.rexhub.createapparel.citizen.population;

import com.rexhub.createapparel.entity.*;
import com.rexhub.createapparel.commerce.Store;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.block.entity.*;
import com.rexhub.createapparel.garment.*;
import com.rexhub.createapparel.init.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import java.util.*;
import static com.rexhub.createapparel.citizen.population.Scene.*;

final class Fixtures {
    static final List<Mannequin> mannequins=new ArrayList<>();
    static final List<ClothingRackBlockEntity> racks=new ArrayList<>();
    static final List<Store> stores=new ArrayList<>();
    static final List<Store.Order> orders=new ArrayList<>();
    static final boolean[] busy=new boolean[2];
    static int displays,mirrors,customers;
    static final BlockPos CENTER=new BlockPos(0,-58,8);
    static final int[][] MALL={{0,0,0},{100,0,0},{0,32,0},{0,0,4},{100,32,0},{100,32,4},{250,64,8},{500,128,16}};
    static void init(ServerLevel l){
        com.rexhub.createapparel.perf.MirrorProbe.scene = name;
        MovingMirror.clear();
        displays=mirrors=customers=0;
        stores.forEach(Store::clear); stores.clear(); orders.clear(); Arrays.fill(busy,false);
        mannequins.forEach(Mannequin::discard); mannequins.clear(); racks.clear();
        if(name.equals("RQA")) RackChecks.setup(l);
        if(name.startsWith("W")){
            int[] spec=MALL[Integer.parseInt(name.split("_")[0].substring(1))-1];
            customers=spec[0]; displays=spec[1]; mirrors=spec[2];
            if(customers>0&&displays>0){
                for(int x:new int[]{-7,7}){
                    var store=new Store(l,new BlockPos(x,-60,15),5,x<0);
                    stores.add(store);
                    var buyer=store.spawn(new BlockPos(x,-60,16),true);
                    buyer.wallet().currency(com.rexhub.createapparel.commerce.Currency.current());
                    buyer.wallet().set(500);
                    orders.add(new Store.Order(store,buyer));
                    store.buyer();
                    customers-=3;
                }
            }
            if(name.equals("W08_wall") || name.equals("W08_blank") || name.equals("W08_mix") || name.equals("W08_eye") || name.equals("W08_slit")) {
                if(name.equals("W08_blank"))mirrors=0;
                for(int x=-6;x<=7;x++) for(int y=-58;y<=-53;y++)
                    if(!name.equals("W08_slit") || (x!=-4 && x!=4))
                        place(l,new BlockPos(x,y,31),Blocks.STONE.defaultBlockState());
            }
            if(name.equals("W08_mix")) mirror(l,new BlockPos(10,-56,20));
            for(int i=0;i<mirrors;i++)
                mirror(l,new BlockPos((i%2==0?-4:4)+(i/2)%2,-58+i/4,displays>32?32:23));
            l.getServer().getPlayerList().getPlayers().get(0).connection.teleport(.5,-56,.5,0,10);
        }
        if(name.endsWith("sale") || name.endsWith("manual")) stores.add(new Store(l,new BlockPos(0,-60,-12),1,true));
        if(name.equals("DR_1_tag_sale") || name.equals("DR_1_edit_sale")) l.getServer().getPlayerList().getPlayers().get(0).connection.teleport(-10.5,-60,14.5,0,12);
        if(name.startsWith("M")) mirrors(l);
        if(name.startsWith("DM_1_")) {
            l.getServer().getPlayerList().getPlayers().get(0).connection.teleport(.5,-60,.5,0,10);
            if(name.contains("_moving_") || name.contains("_ride_")) MovingMirror.setup(l);
            if(name.contains("_mirror_")) for(int x=-2;x<=2;x++) for(int y=-60;y<=-57;y++)
                mirror(l,new BlockPos(x,y,10));
        }
        if(name.startsWith("D")) displays=Integer.parseInt(name.split("_")[1]);
        for(int i=0;i<displays;i++) display(l,i);
    }
    static void mirror(ServerLevel l,BlockPos p){
        if(name.endsWith("P")) place(l,p.south(),Blocks.STONE.defaultBlockState());
        place(l,p,(name.endsWith("P")?ModMirrors.MIRROR_PANEL:ModMirrors.MIRROR_BLOCK).get().defaultBlockState());
    }
    static void wall(ServerLevel l,int x,int width,boolean solid){
        for(int a=x;a<x+width;a++) for(int j=-3;j<=3;j++)
            place(l,CENTER.offset(a,j,-2),(solid?Blocks.STONE:Blocks.AIR).defaultBlockState());
    }
    static void mirrors(ServerLevel l){
        String type=name.replaceFirst("P$","");
        double distance=type.startsWith("MD")?Double.parseDouble(type.substring(2))/10:7.5;
        double face=8+(name.endsWith("P")?.937:0);
        l.getServer().getPlayerList().getPlayers().get(0).connection.teleport(.5,-59.12,face-distance,0,0);
        switch(type){
            case "M01" -> {}
            case "Mglass" -> {
                mirror(l,CENTER);
                for(int x=-3;x<=3;x++)for(int y=-2;y<=2;y++)
                    place(l,CENTER.offset(x,y,-2),Blocks.GLASS.defaultBlockState());
            }
            case "Mship" -> { mirror(l,CENTER); ShipOccluder.create(l); }
            case "Mside" -> {
                mirror(l,CENTER);
                wall(l,0,1,true);
                for(int z=3;z<=6;z++) for(int y=-59;y<=-57;y++) mirror(l,new BlockPos(4,y,z));
            }
            case "Mhold","Mlong","Mbusy" -> {
                for(int x=-2;x<=1;x++)for(int y=-2;y<=1;y++)mirror(l,CENTER.offset(x,y,!type.equals("Mbusy") && x<0 ? 1 : 0));
                for(int x=3;x<=5;x++)for(int y=-1;y<=1;y++) mirror(l,CENTER.offset(x,y,-3));
                wall(l,-2,4,true);
            }
            case "Mcart","Mtrain" -> MovingMirror.setup(l);
            case "Mcover" -> {
                for(int x=-3;x<=2;x++)for(int y=-2;y<=2;y++)mirror(l,CENTER.offset(x,y,0));
                wall(l,-4,9,true);
                mirror(l,CENTER.offset(4,0,-3));
            }
            case "MVD" -> {
                customers=3;
                l.getServer().getPlayerList().getPlayers().get(0).connection.teleport(0,-60,.5,0,0);
                for(int y=-60;y<=-58;y++) for(int x=-1;x<=0;x++){
                    mirror(l,new BlockPos(x,y,8));
                    mirror(l,new BlockPos(x,y,-4));
                }
            }
            case "MVP","MVPWalk" -> {
                customers=3;
                l.getServer().getPlayerList().getPlayers().get(0).connection.teleport(0,-60,.5,0,0);
                for(int i=-2;i<2;i++) for(int j=-60;j<-57;j++){
                    var p=new BlockPos(i,j,i<0?6:7);
                    place(l,p.south(),Blocks.STONE.defaultBlockState());
                    place(l,p,ModMirrors.MIRROR_PANEL.get().defaultBlockState());
                }
            }
            case "M03","M04","M10","M11","M13" -> {
                int w=type.equals("M03")?2:type.equals("M13")?12:4;
                for(int x=-w/2;x<w/2;x++) for(int y=-2;y<(w==2?0:w==4?2:5);y++)
                    mirror(l,CENTER.offset(x,w==2?y+2:y,0));
            }
            case "M05","M06" -> {
                for(int i=0;i<4;i++) mirror(l,CENTER.offset(i*3-5,0,type.equals("M06")?i:0));
            }
            case "M07" -> {mirror(l,CENTER);mirror(l,CENTER.north(11));}
            case "M08" -> {
                for(int i=0;i<4;i++){
                    mirror(l,CENTER.east(i));mirror(l,CENTER.east(3).north(i+1));
                }
            }
            case "M12" -> {mirror(l,CENTER.west(3));mirror(l,CENTER.east(3));wall(l,1,4,true);}
            case "ML" -> {
                for(int i=0;i<6;i++) {
                    mirror(l,CENTER.offset(i-3,-2,0)); if(i!=0) mirror(l,CENTER.offset(-3,i-2,0));
                }
            }
            default -> mirror(l,CENTER);
        }
        if(type.equals("Mreload")||type.equals("M09")||type.equals("M10")) wall(l,-4,9,true);
        if(type.equals("M11")||type.equals("MT6")) wall(l,-4,4,true);
    }
    static void commerce(ServerLevel l){
        if(name.equals("Mtrain") || name.equals("Mcart") || name.contains("_moving_") || name.contains("_ride_")) MovingMirror.move();
        if((name.equals("Mbusy") || name.equals("Mlong")) && tick%50==0) wall(l,-2,4,tick%100==0);
        if(name.equals("Mship") && tick%40==0) ShipOccluder.move(l);
        if(name.equals("Mhold")) {
            int t=(tick-200)%160;
            if(t==0 || t==100) wall(l,-2,4,t==0);
        }
        if(name.equals("W08_eye"))l.getServer().getPlayerList().getPlayers().get(0).connection
                .teleport(.5+Math.sin(tick*.08)*1.5,-56,.5,0,10);
        if(name.equals("W08_door") && tick%40==0)
            for(int x=-6;x<=7;x++)for(int y=-58;y<=-53;y++)
                place(l,new BlockPos(x,y,30),(tick%80==0?Blocks.STONE:Blocks.AIR).defaultBlockState());
        if(stores.isEmpty())return;
        if(tick%10==0) stores.forEach(Store::keepAlive);
        if(tick==40){
            stores.forEach(Store::verify);
            if(name.endsWith("sale")) stores.get(0).register(mannequins,racks);
            else if(!orders.isEmpty()) for(int i=0;i<stores.size();i++)
                stores.get(i).register(mannequins.subList(i,i+1),racks.subList(i,i+1));
        }
        if(tick<50)return;
        for(int i=0;i<orders.size();i++){
            var order=orders.get(i);
            if(busy[i]) busy[i]=!order.tick();
            else if(tick%40==i*10) busy[i]=order.buy();
            if(tick%200==60+i*20) stores.get(i).browse();
        }
    }
    static void move(ServerLevel l){
        double t=Math.sin(tick*Math.PI/80);
        var player=l.getServer().getPlayerList().getPlayers().get(0);
        switch(name){
            case "MT1" -> player.connection.teleport(.5,-59.12,.5,(float)t,0);
            case "MT2","MT6" -> player.connection.teleport(.5+4*t,-59.12,.5,0,0);
            case "MT3","MT4" -> player.connection.teleport(.5,-59.12,-8+14*(name.equals("MT3")?tick%160:159-tick%160)/160.,0,0);
            case "MT5" -> player.connection.teleport(.5,-59.12,.5,tick%80<40?0:80,0);
            case "MT7" -> {if(tick%40==0) wall(l,-4,9,tick%80==0);}
            case "MT8" -> {if(tick%40==0) place(l,CENTER,(tick%80==0?Blocks.AIR:ModMirrors.MIRROR_BLOCK.get()).defaultBlockState());}
            case "M14" -> {
                if(tick%10==0){
                    place(l,CENTER.east(((tick-10)/10)%4),Blocks.AIR.defaultBlockState());
                    mirror(l,CENTER.east(tick/10%4));
                }
            }
        }
    }
    static void display(ServerLevel l,int i){
        boolean all=name.startsWith("DX")||name.startsWith("W");
        boolean empty=name.endsWith("empty");
        int cols=displays<=32?8:16;
        var pos=new BlockPos((i%cols-cols/2)*3,-60,cols+9+i/cols*4);
        var shirt=new ItemStack(name.endsWith("mix") && i%2==1?ModItems.PULLOVER_HOODIE.get():ModItems.SHIRT_LONGSLEEVES.get());
        if(name.endsWith("manual")) shirt = new ItemStack(ModItems.T_SHIRT.get());
        if(name.endsWith("color")){
            var data=GarmentData.defaultFor(GarmentDefinitionManager.get(ModItems.SHIRT_LONGSLEEVES.getId()).orElseThrow());
            new GarmentData(data.material(),data.design(),com.rexhub.createapparel.material.FabricColor.values()[i%16],data.secondaryColor(),data.accentColor()).write(shirt);
        }
        if(all||name.startsWith("DH")){
            place(l,pos.south(),Blocks.STONE.defaultBlockState());
            place(l,pos,ModBlocks.WALL_HANGER.get().defaultBlockState());
            if(!empty&&!((WallHangerBlockEntity)l.getBlockEntity(pos)).insert(shirt.copy(),false))
                throw new IllegalStateException("hanger");
        }
        if(all||name.startsWith("DR")){
            var p=pos.east(1);
            var state=ModBlocks.CLOTHING_RACK.get().defaultBlockState();
            place(l,p,state); place(l,p.above(),state.setValue(ClothingRackBlock.HALF,DoubleBlockHalf.UPPER));
            var rack=(ClothingRackBlockEntity)l.getBlockEntity(p);
            racks.add(rack);
            if(!empty&&!name.endsWith("sale")) for(int s=0;s<4;s++){
                if(rack.isSlotUsable(s)&& (s==1||name.endsWith("max")||name.endsWith("manual")||all) && !rack.insert(s,shirt.copy(),false))
                    throw new IllegalStateException("rack");
            }
        }
        if(all||name.startsWith("DM")){
            var variant = name.contains("_slim_") ? MannequinVariant.FULL_BLACK_SLIM : MannequinVariant.FULL_WHITE_CLASSIC;
            var man=Objects.requireNonNull(ModEntities.mannequins().get(variant).get().create(l));
            man.moveTo(pos.getX()+1.5,-60,pos.getZ()+2.5,180,0);
            if(name.startsWith("DM_1_")) {
                boolean mirror=name.contains("_mirror_") || name.contains("_moving_");
                man.moveTo(mirror?1.2:.5,-60,name.contains("_near_") || mirror?3.5:15.5,180,0);
            }
            var state=man.mannequinState();
            if(!empty) state.loadout().setStackInSlot(GarmentSlot.TOP.ordinal(),shirt.copy());
            if(name.endsWith("layer") || name.contains("_change_")) {
                state.loadout().deserializeNBT(EnvelopeRenderClientChecks.outfit(10).serializeNBT());
                man.syncState();
            }
            if(name.contains("_pressure_")) {
                var stack=state.loadout().getStack(GarmentSlot.TOP).copy();
                var data=GarmentData.defaultFor(GarmentDefinitionManager.get(ModItems.T_SHIRT.getId()).orElseThrow());
                new GarmentData(data.material(),data.design(),com.rexhub.createapparel.material.FabricColor.values()[i%16],
                        data.secondaryColor(),data.accentColor()).write(stack);
                state.loadout().setStackInSlot(GarmentSlot.TOP.ordinal(),stack);
                state.setPose(MannequinForm.FULL.poses().get(i/16),MannequinForm.FULL);
                man.syncState();
            }
            if(name.endsWith("pose_layer")) {
                state.setPose(i%2==0 ? PosePreset.WALKING : PosePreset.HAND_ON_HIP,MannequinForm.FULL);
                man.syncState();
            }
            if(name.endsWith("pose")) state.setPose(List.of(PosePreset.WALKING,PosePreset.CASUAL,PosePreset.STANDING).get(i%3),MannequinForm.FULL);
            if(!l.addFreshEntity(man)) throw new IllegalStateException("mannequin");
            if(name.contains("_ride_")) MovingMirror.ride(man);
            mannequins.add(man);
        }
    }
}
