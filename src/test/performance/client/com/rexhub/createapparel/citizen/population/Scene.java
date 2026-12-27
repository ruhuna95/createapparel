package com.rexhub.createapparel.citizen.population;

import com.rexhub.createapparel.apparel.*;
import com.rexhub.createapparel.entity.*;
import com.rexhub.createapparel.init.*;
import com.rexhub.createapparel.commerce.ShoppingVisual;
import com.rexhub.createapparel.garment.*;
import com.rexhub.createapparel.material.FabricColor;
import com.rexhub.createapparel.perf.Probe;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import java.util.*;

final class Scene {
    static final List<Citizen> people=new ArrayList<>();
    static String name;
    static int tick;
    static final List<BlockPos> blocks=new ArrayList<>();
    static void place(ServerLevel level,BlockPos pos,net.minecraft.world.level.block.state.BlockState state) {
        level.setBlock(pos,state,2); blocks.add(pos);
    }

    static void setup(ServerLevel level,String scenario){
        people.forEach(Citizen::discard); people.clear();
        for(var p:blocks) level.setBlock(p,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),2);
        blocks.clear();
        name=scenario; tick=0;
        level.setDayTime(6000); level.setWeatherParameters(100000,0,false,false);
        for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_WEATHER_CYCLE))
            level.getGameRules().getRule(rule).set(false,level.getServer());
        var player=level.getServer().getPlayerList().getPlayers().get(0);
        player.getAbilities().flying=true; player.onUpdateAbilities();
        player.connection.teleport(.5,-56,.5,0,10);
        if (System.getProperty("bench.batch", "").startsWith("rack") || vertexRun()) {
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());
            var bounds = new net.minecraft.world.phys.AABB(-80, -64, -40, 80, 0, 80);
            level.getEntitiesOfClass(com.simibubi.create.content.logistics.box.PackageEntity.class, bounds)
                    .forEach(net.minecraft.world.entity.Entity::discard);
        }
        Fixtures.init(level);
        if(vertexRun()||name.startsWith("D")||name.startsWith("W")) clearDrops(level);
        if(name.equals("SHOP")) player.connection.teleport(-5.105,-60,-1.929,-23.36f,11.1f);
        Probe.forced=name.matches("L[0-3]")?Integer.parseInt(name.substring(1)):
                name.startsWith("CQ0") && name.endsWith("Fixed")?0:name.matches("CQ[0-3]")?Integer.parseInt(name.substring(2)):-1;
        int count=name.equals("Cmany") ? 500 : name.matches("[CN][0-9]+")?Integer.parseInt(name.substring(1)):name.startsWith("C")||name.startsWith("L")?100:0;
        count+=Fixtures.customers;
        for(int i=0;i<count;i++){
            var c=Objects.requireNonNull(ModEntities.CITIZEN.get().create(level));
            c.setUUID(new UUID(86,i)); c.getRandom().setSeed(i);
            c.setNoAi(true); c.setInvulnerable(true);
            boolean near=name.startsWith("N");
            double z=near?6+(i%25)*.2:10+(i%25)*2.35;
            if(name.startsWith("W")) z=7+(i%25)*.55;
            if(name.startsWith("CQ0")) z=2.5+(i%25)*.37;
            double x=((i*17%41)-20)*z*.045;
            c.moveTo(.5+x,-60,.5+z,180,0);
            if(name.startsWith("MV")) c.moveTo(0,-60,2+i,180,0);
            if(name.equals("CA08")) c.showShoppingVisual(ShoppingVisual.of(
                    new ItemStack(com.rexhub.createapparel.commerce.ShoppingBags.ITEMS.get(i%4).get()),ShoppingVisual.Motion.CARRY,Long.MAX_VALUE));
            if(name.equals("CA07")) c.showShoppingVisual(ShoppingVisual.of(
                    new ItemStack(ModItems.T_SHIRT.get()),ShoppingVisual.Motion.CARRY,Long.MAX_VALUE));
            if(name.equals("CA01F")||name.matches("CQ[0-3]")||name.endsWith("Fixed")) c.setBehavior(CitizenBehaviorState.posed(PosePreset.STANDING));
            var outfit=outfit(i);
            c.citizenState().loadout().deserializeNBT(outfit.serializeNBT());
            if(name.equals("Cmix") || name.equals("Cmany") || name.equals("CG10")||name.matches("[CN][0-9]+")||name.startsWith("W")){
                var a=CitizenAppearance.DEFAULT;
                boolean mixed = name.equals("Cmix") || name.equals("Cmany");
                c.citizenState().setAppearance(new CitizenAppearance(mixed ? SkinTone.values()[i%9] : a.skinTone(),ArmProfile.values()[i%2],
                        ChestProfile.values()[i%ChestProfile.values().length],net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                                "createapparel",List.of("short","mash","ponytail","medium").get(i%4)),mixed ? (0x302010 + i*75413) & 0xffffff : 0x302010+i%20*65536,a.eyeColorRgb()));
            }
            if(!level.addFreshEntity(c)) throw new IllegalStateException("Citizen spawn "+i);
            c.syncState(); people.add(c);
            if(name.equals("CA05")||name.equals("CA06")){
                var seat=new BlockPos(i%10*2-9,-60,12+i/10*3);
                place(level,seat,com.simibubi.create.AllBlocks.SEATS.get(DyeColor.WHITE).getDefaultState());
                if(name.equals("CA06")) place(level,seat.north(),com.simibubi.create.AllBlocks.STOCK_TICKER.getDefaultState());
                c.moveTo(seat.getX()+.5,seat.getY(),seat.getZ()+.5);
                com.simibubi.create.content.contraptions.actors.seat.SeatBlock.sitDown(level,seat,c);
            }
        }
    }

    static boolean vertexRun() { return System.getProperty("bench.batch", "").matches("(vert|mat).*"); }

    static void clearDrops(ServerLevel level){
        var bounds=new net.minecraft.world.phys.AABB(-80,-64,-40,80,0,80);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,bounds)
                .forEach(net.minecraft.world.entity.Entity::discard);
        if ((name.startsWith("D") && System.getProperty("bench.batch", "").startsWith("rack"))
                || (vertexRun() && (tick == 0 || !name.startsWith("W"))))
            level.getEntitiesOfClass(com.simibubi.create.content.logistics.box.PackageEntity.class, bounds)
                    .forEach(net.minecraft.world.entity.Entity::discard);
    }
    static ApparelLoadout outfit(int i){
        var set=EnvelopeRenderClientChecks.outfit(switch(name){
            case "CG02" -> 7;
            case "CG03","CG04","CG08","CG09" -> 1;
            case "CG05" -> 0;
            case "CG06","CQ0layer","CQ0layerFixed" -> 10;
            case "CQ0mix","CQ0mixFixed" -> 7;
            case "CG07" -> 5;
            default -> new int[]{0,1,5,7,8,10,11}[i%7];
        });
        switch(name){
            case "CQ0mix","CQ0mixFixed" -> {
                var shirt=set.getStack(GarmentSlot.TOP).copy();
                var definition=GarmentDefinitionManager.get(ModItems.SHIRT_LONGSLEEVES.getId()).orElseThrow();
                var data=GarmentData.defaultFor(definition);
                var designs=definition.designs().stream().sorted().toList();
                new GarmentData(data.material(),designs.get(i%designs.size()),FabricColor.values()[i%16],
                        data.secondaryColor(),data.accentColor()).write(shirt);
                set.setStackInSlot(GarmentSlot.TOP.ordinal(),shirt);
                if(i%2==1)set.setStyle(GarmentSlot.TOP,"sleeves","rolled");
            }
            case "CG01" -> {return new ApparelLoadout();}
            case "CG04" -> set.setStackInSlot(GarmentSlot.BOTTOM.ordinal(),new ItemStack(ModItems.A_LINE_SKIRT_LONG.get()));
            case "CG09" -> {
                var stack=set.getStackInSlot(GarmentSlot.BOTTOM.ordinal());
                var data=GarmentData.defaultFor(GarmentDefinitionManager.get(ModItems.A_LINE_SKIRT_KNEE.getId()).orElseThrow());
                new GarmentData(data.material(),data.design(),FabricColor.values()[i%16],data.secondaryColor(),data.accentColor()).write(stack);
            }
        }
        return set;
    }

    static void step(ServerLevel level){
        tick++;
        if (name.equals("RQA")) RackChecks.step(level);
        if(name.startsWith("M")) Fixtures.move(level);
        if (tick == 60 && !name.equals("SHOP")) clearDrops(level);
        Fixtures.commerce(level);
        if (name.equals("DR_1_edit_sale")) RackChecks.trade(level, tick);
        if(name.equals("MVPWalkP")) for(var c:people) c.setPos(.26*Math.sin(tick*.4),-60,c.getZ());
        if (name.equals("CROSS")) {
            int i = 0;
            for(var c:people) {
                double z = 40 + 34 * Math.cos(tick * Math.PI / 85) + (i % 10) * .13;
                c.setPos(.5 + ((i++ * 17 % 41) - 20) * z * .045, -60, .5 + z);
                c.hurtMarked = true;
            }
        }
        if (name.equals("CSTATE") && tick % 20 == 0) {
            for(var c:people) {
                c.setBehavior(tick % 40 == 0 ? CitizenBehaviorState.posed(PosePreset.STANDING) : CitizenBehaviorState.DEFAULT);
                c.syncState();
            }
        }
        if (name.equals("CFIT") && tick % 20 == 0) {
            int step = tick / 20;
            for (int i = 0; i < people.size(); i++) {
                var c = people.get(i);
                var a = c.citizenState().appearance();
                c.citizenState().setAppearance(new CitizenAppearance(a.skinTone(), ArmProfile.values()[step % 2],
                        ChestProfile.values()[step % ChestProfile.values().length], net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                                "createapparel", List.of("short","mash","medium").get(step % 3)),
                        a.hairColorRgb(), a.eyeColorRgb()));
                if (step % 2 == 0) c.citizenState().loadout().deserializeNBT(outfit(i + step).serializeNBT());
                c.syncState();
            }
        }
        if(!name.startsWith("CA")&&!name.startsWith("W")) return;
        for(int i=0;i<people.size();i++){
            var c=people.get(i);
            String action=name.equals("CA10")||name.startsWith("W")?switch(i%5){
                case 0,1 -> "CA03"; case 2 -> "CA04"; case 3 -> "CA09"; default -> "CA01";
            }:name;
            if(action.equals("CA03") || action.equals("CA04") && tick%160<80)
                c.setPos(c.getX()+.1*(tick%80<40?1:-1),c.getY(),c.getZ());
            if(action.equals("CA09") && tick%40==1) c.showShoppingVisual(ShoppingVisual.of(
                    new ItemStack(i%2==0?Items.BREAD:Items.POTION),i%2==0?ShoppingVisual.Motion.EAT:ShoppingVisual.Motion.DRINK,level.getGameTime()+40));
        }
    }
}
