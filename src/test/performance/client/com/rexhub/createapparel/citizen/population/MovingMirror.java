package com.rexhub.createapparel.citizen.population;

import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.contraptions.mounted.MountedContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;

final class MovingMirror extends MountedContraption {
    private static OrientedContraptionEntity structure;
    private static Minecart cart;

    private MovingMirror(ServerLevel level,BlockPos pos){
        anchor=pos;
        bounds=new AABB(BlockPos.ZERO);
        if(Scene.name.contains("_ride_")){
            var seat=com.simibubi.create.AllBlocks.SEATS.get(net.minecraft.world.item.DyeColor.WHITE).getDefaultState();
            addBlock(level,pos,Pair.of(new StructureBlockInfo(pos,seat,null),null));
            seats.add(BlockPos.ZERO);
        }else if(Scene.name.equals("Mcart")){
            for(int x=-1;x<=1;x++) for(int y=-1;y<=1;y++){
                var block=pos.offset(x,y,0);
                addBlock(level,block,Pair.of(new StructureBlockInfo(block,Blocks.STONE.defaultBlockState(),null),null));
            }
        }else{
            var mirror=java.util.Objects.requireNonNull(level.getBlockEntity(pos));
            addBlock(level,pos,Pair.of(new StructureBlockInfo(pos,level.getBlockState(pos),mirror.saveWithFullMetadata()),mirror));
        }
        startMoving(level);
    }

    static void setup(ServerLevel level){
        var pos=Fixtures.CENTER;
        if(Scene.name.contains("_ride_")) pos=pos.south(8);
        else Fixtures.mirror(level,pos);
        if(Scene.name.equals("Mcart")) pos=pos.north(3);
        structure=OrientedContraptionEntity.create(level,new MovingMirror(level,pos), Direction.NORTH);
        Scene.place(level,pos,Blocks.AIR.defaultBlockState());
        structure.setPos(.5,-58, pos.getZ());
        cart=new Minecart(level,.5,-58, pos.getZ());
        cart.setNoGravity(true);
        if(!level.addFreshEntity(cart)||!level.addFreshEntity(structure)||!structure.startRiding(cart,true))
            throw new IllegalStateException("Moving mirror");
    }

    static void ride(com.rexhub.createapparel.entity.Mannequin stand) {
        structure.addSittingPassenger(stand,0);
        if (stand.getVehicle()!=structure) throw new AssertionError("Create seat");
    }

    static void move(){
        if(Scene.name.equals("Mcart")) cart.setPos(Scene.tick%80<40?.5:7.5,-58,5);
        else cart.setPos(.5+Math.sin(Scene.tick*.08)*2,-58,Scene.name.contains("_ride_") ? 16 : 8);
    }
    static void clear(){
        if(structure!=null)structure.discard();
        if(cart!=null)cart.discard();
        structure=null;
        cart=null;
    }
}
