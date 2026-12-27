package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.init.*;
import com.rexhub.createapparel.entity.*;
import com.rexhub.createapparel.block.ClothingRackBlock;
import com.rexhub.createapparel.block.entity.ClothingRackBlockEntity;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.rexhub.createapparel.citizen.route.CitizenActivityScheduler;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.content.logistics.packagerLink.*;
import com.simibubi.create.content.logistics.stockTicker.*;
import com.simibubi.create.content.logistics.tableCloth.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.entity.Entity;
import java.util.*;

public final class Store {
    final ServerLevel level;
    final BlockPos pos;
    final StockTickerBlockEntity ticker;
    final PackagerLinkBlockEntity link;
    final List<BlockPos> blocks=new ArrayList<>();
    final List<Entity> entities=new ArrayList<>();
    final List<BlockPos> tables=new ArrayList<>();
    final ItemStack coin=new ItemStack(Currency.current().baseItem());
    public final Citizen keeper;
    Citizen visitor;
    public Store(ServerLevel level,BlockPos pos,int size,boolean bagger){
        this.level=level; this.pos=pos;
        put(pos.north(),Blocks.CHEST.defaultBlockState());
        var chest=(ChestBlockEntity)level.getBlockEntity(pos.north());
        chest.setItem(0,new ItemStack(Items.APPLE,64));
        chest.setItem(1,new ItemStack(ModItems.T_SHIRT.get()));
        put(pos,(bagger?ShoppingBags.BAGGER.get().defaultBlockState():AllBlocks.PACKAGER.getDefaultState())
                .setValue(PackagerBlock.FACING,Direction.SOUTH));
        put(pos.above(),AllBlocks.STOCK_LINK.getDefaultState().setValue(PackagerLinkBlock.FACE,AttachFace.FLOOR));
        link=(PackagerLinkBlockEntity)level.getBlockEntity(pos.above());
        var station=pos.east(2);
        put(station,AllBlocks.STOCK_TICKER.getDefaultState());
        ticker=(StockTickerBlockEntity)level.getBlockEntity(station);
        ticker.behaviour.freqId=link.behaviour.freqId;
        var seat=station.south();
        put(seat,AllBlocks.SEATS.get(DyeColor.WHITE).getDefaultState());
        keeper=spawn(seat, true);
        SeatBlock.sitDown(level,seat,keeper);
        put(pos.east(4),AllBlocks.DEPOT.getDefaultState());
        for(int i=0;i<size;i++){
            var p=pos.offset(i%10-4,0,-3-i/10);
            put(p,AllBlocks.BRASS_TABLE_CLOTH.getDefaultState().setValue(TableClothBlock.HAS_BE,true));
            var cloth=(TableClothBlockEntity)level.getBlockEntity(p);
            cloth.owner=keeper.getUUID();
            cloth.requestData.encodedRequest=PackageOrderWithCrafts.simple(List.of(new BigItemStack(new ItemStack(Items.APPLE),1)));
            cloth.requestData.targetOffset=station.subtract(p);
            cloth.priceTag.setFilter(coin.copy()); cloth.priceTag.count=1; cloth.notifyUpdate();
            tables.add(p);
        }
    }

    public void keepAlive(){ LogisticallyLinkedBehaviour.keepAlive(link.behaviour); }
    public void verify(){
        keepAlive();
        if(!keeper.onCreateSeat()||!ticker.getBlockPos().equals(StockTickerInteractionHandler.getStockTickerPosition(keeper)))
            throw new IllegalStateException("Stock Keeper");
        if(ticker.getAccurateSummary().getCountOf(new ItemStack(Items.APPLE))<1)
            throw new IllegalStateException("No stock");
        for(var p:tables) if(!Offer.at(level,p).get(0).stocked(level)) throw new IllegalStateException("Offer "+p);
    }
    void put(BlockPos p,BlockState state){
        level.setBlock(p,state,2); blocks.add(p);
    }
    public Citizen spawn(BlockPos p,boolean fixed){
        var citizen=Objects.requireNonNull(ModEntities.CITIZEN.get().create(level));
        citizen.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,180,0);
        citizen.setNoAi(fixed); citizen.setInvulnerable(true); citizen.getRandom().setSeed(86+entities.size());
        if(!level.addFreshEntity(citizen))throw new IllegalStateException("Citizen");
        entities.add(citizen); return citizen;
    }
    public Citizen buyer(){
        var c=spawn(pos.south(),false);
        c.wallet().currency(Currency.current()); c.wallet().set(100);
        CitizenActivityScheduler.get(level).forceActive(c,CitizenActivityScheduler.Reason.INTERACTION,10000);
        visitor=c;
        return c;
    }
    public void browse(){if(visitor!=null&&visitor.shopping().idle()) select(visitor);}
    public void clear(){
        entities.forEach(Entity::discard);
        Collections.reverse(blocks);
        for(var p:blocks) level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
    }
    public void register(List<Mannequin> mannequins,List<ClothingRackBlockEntity> racks){
        var player=new ServerPlayer(level.getServer(),level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Shopper"));
        player.setPos(pos.getX()+2,pos.getY(),pos.getZ()-1);
        var shirt=new ItemStack(ModItems.T_SHIRT.get());
        var order=PackageOrderWithCrafts.simple(List.of(new BigItemStack(shirt,1)));
        for(boolean rack:new boolean[]{false,true}){
            if(rack?racks.isEmpty():mannequins.isEmpty()) continue;
            var item=new ItemStack(rack?ModItems.CLOTHING_RACK.get():ModItems.FULL_MANNEQUIN_WHITE_CLASSIC.get());
            player.setItemInHand(InteractionHand.MAIN_HAND,item);
            var status=SalesDisplay.register(player,ticker,order,"");
            if(status!=ShopCheck.OK) throw new IllegalStateException(status.toString());
            if(rack) for(var r:racks){
                r.display().place(level,UUID.randomUUID(),item);
                r.display().price(0,coin,1); r.sync();
            }
            else for(var m:mannequins){
                m.mannequinState().loadout().setStackInSlot(GarmentSlot.TOP.ordinal(),shirt.copy());
                m.mannequinState().display().place(level,m.getUUID(),item);
                m.mannequinState().display().price(GarmentSlot.TOP.ordinal(),coin,1);
                m.syncState();
            }
        }
    }
    public void displays(){
        var p=pos.west(3);
        var lower=ModBlocks.CLOTHING_RACK.get().defaultBlockState();
        put(p,lower); put(p.above(),lower.setValue(ClothingRackBlock.HALF,DoubleBlockHalf.UPPER));
        var man=Objects.requireNonNull(ModEntities.mannequins().get(MannequinVariant.FULL_WHITE_CLASSIC).get().create(level));
        man.moveTo(p.getX()+1.5,p.getY(),p.getZ()+.5,180,0);
        if(!level.addFreshEntity(man)) throw new IllegalStateException("Mannequin");
        entities.add(man);
        register(List.of(man),List.of((ClothingRackBlockEntity)level.getBlockEntity(p)));
    }
    public static boolean select(Citizen citizen){
        citizen.intents().cancel();
        citizen.shopping().load(new net.minecraft.nbt.CompoundTag());
        citizen.citizenState().fashion().cooldown(0);
        return citizen.shopping().start();
    }
    public void shopping(Citizen buyer, boolean save){
        var offer=Offer.at(level,tables.get(0)).get(0);
        var tag=new net.minecraft.nbt.CompoundTag();
        tag.put("Origin",offer.source().save());
        tag.put("Goods",new PackageOrder(offer.goods()).write());
        if(save){
            buyer.wallet().currency(Currency.current()); buyer.wallet().set(0);
            tag.putString("Step","SAVING"); tag.putInt("MissingDay",-1); tag.putLong("Goal",1);
            tag.putUUID("District",Objects.requireNonNull(buyer.citizenState().population().districtId()));
            tag.put("Payment",offer.payment().save(new net.minecraft.nbt.CompoundTag()));
            tag.putInt("Quantity",offer.amount());
        }else{
            var delivery=new Delivery();
            if(!CitizenCheckout.order(buyer,offer,delivery)) return;
            tag.putString("Step","DELIVERY"); tag.put("Delivery",delivery.save());
        }
        buyer.shopping().load(tag);
    }
    public void obstruct(){
        var nearest=pos.west();
        for(var p:List.of(nearest.west(),nearest.north(),nearest.south()))
            for(int y=0;y<3;y++) put(p.above(y),Blocks.STONE.defaultBlockState());
        put(nearest.above(2),Blocks.STONE.defaultBlockState());
    }
    public static final class Order {
        final Delivery delivery=new Delivery();
        final Citizen buyer;
        final Store store;
        public Order(Store store,Citizen buyer){
            this.store=store; this.buyer=buyer;
        }
        public void waitFor(int index){
            delivery.begin(buyer,Offer.at(store.level,store.tables.get(0)).get(0),new UUID(2,index),index,Currency.current(),1);
            delivery.confirm();
        }
        public boolean buy(){
            return CitizenCheckout.order(buyer,Offer.at(store.level,store.tables.get(0)).get(0),delivery);
        }
        public boolean tick(){return delivery.tick(buyer,buyer.shopping());}
    }
}
