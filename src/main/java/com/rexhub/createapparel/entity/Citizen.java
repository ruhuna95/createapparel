package com.rexhub.createapparel.entity;

import com.rexhub.createapparel.citizen.CitizenOutfitPreset;
import com.rexhub.createapparel.citizen.CitizenBehaviorGoal;
import com.rexhub.createapparel.citizen.CitizenNavigation;
import com.rexhub.createapparel.citizen.CitizenLookController;
import com.rexhub.createapparel.commerce.ShoppingVisual;
import com.mojang.serialization.Dynamic;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

public final class Citizen extends PathfinderMob {
    private static final EntityDataAccessor<CompoundTag> DATA_STATE =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Boolean> DATA_STANDING_ON_TRANSPORT =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> DATA_SHOPPING_VISUAL =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.COMPOUND_TAG);
    private ShoppingVisual shoppingVisual = ShoppingVisual.NONE;
    private final CitizenState citizenState = new CitizenState();
    private final com.rexhub.createapparel.citizen.CitizenInteractionController interaction =
            new com.rexhub.createapparel.citizen.CitizenInteractionController(this);
    private float ageScale = 1;
    private final com.rexhub.createapparel.fashion.CitizenFashionController fashionController = new com.rexhub.createapparel.fashion.CitizenFashionController(this);
    public com.rexhub.createapparel.fashion.CitizenFashionController fashionController() { return fashionController; }
    private CitizenBehaviorState observedBehavior = CitizenBehaviorState.DEFAULT;
    private final CitizenLookController lookController = new CitizenLookController(this);
    private final com.rexhub.createapparel.citizen.population.CitizenIntentController intents = new com.rexhub.createapparel.citizen.population.CitizenIntentController(this);
    private final com.rexhub.createapparel.citizen.route.CitizenRouteMovement routeMovement =
            new com.rexhub.createapparel.citizen.route.CitizenRouteMovement(this);

    public Citizen(EntityType<? extends Citizen> type, Level level) {
        super(type, level);
        moveControl = new com.rexhub.createapparel.citizen.CitizenMoveControl(this);
        setPersistenceRequired();
        if (!level.isClientSide) {
            CitizenOutfitPreset.DEFAULT.equip(citizenState);
        }
        citizenState.setChangeListener(this::syncState);
        syncState();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.25);
    }

    public CitizenState citizenState() { return citizenState; }
    public ShoppingVisual shoppingVisual() { return shoppingVisual; }

    public void showShoppingVisual(ShoppingVisual visual) {
        if (visual != shoppingVisual) entityData.set(DATA_SHOPPING_VISUAL, visual.save());
    }

    public boolean standingOnTransport() { return entityData.get(DATA_STANDING_ON_TRANSPORT); }
    public void setStandingOnTransport(boolean standing) { entityData.set(DATA_STANDING_ON_TRANSPORT, standing); }
    public com.rexhub.createapparel.citizen.CitizenInteractionController interaction() { return interaction; }

    @Override
    public boolean isEffectiveAi() { return (interaction == null || !interaction.active()) && super.isEffectiveAi(); }
    public com.rexhub.createapparel.citizen.population.CitizenIntentController intents() { return intents; }
    public com.rexhub.createapparel.citizen.route.CitizenRouteMovement routeMovement() { return routeMovement; }

    @Override
    protected Brain<Citizen> makeBrain(Dynamic<?> data) { return CitizenLookController.createBrain(data); }

    @Override
    @SuppressWarnings("unchecked")
    public Brain<Citizen> getBrain() { return (Brain<Citizen>) super.getBrain(); }

    @Override
    protected void customServerAiStep() {
        try (var diagnosticScope = com.rexhub.createapparel.citizen.population.CitizenSystemMetrics.measure("lookBrain")) { lookController.tick(); }
    }

    public void syncState() {
        refreshAgeDimensions();
        if (!level().isClientSide) {
            if (!citizenState.behavior().equals(observedBehavior)) {
                if (routeMovement != null) routeMovement.reset();
                com.rexhub.createapparel.citizen.route.CitizenPathfindingScheduler.get((net.minecraft.server.level.ServerLevel) level()).cancel(this);
                getNavigation().stop();
                setZza(0);
                setXxa(0);
                observedBehavior = citizenState.behavior();
                com.rexhub.createapparel.citizen.population.CitizenPopulationManager.get((net.minecraft.server.level.ServerLevel) level()).modeChanged(this);
            }
            entityData.set(DATA_STATE, citizenState.serializeNBT());
        }
    }

    public boolean setBehavior(CitizenBehaviorState behavior) {
        if (level().isClientSide || getUUID().equals(behavior.followTargetUuid())) return false;
        intents.playerOverride();
        getNavigation().stop();
        citizenState.setBehavior(behavior);
        return true;
    }

    public void setPoseYaw(float yaw) {
        if (level().isClientSide || citizenState.behavior().mode() != CitizenBehaviorMode.POSE) return;
        interaction.resumeYaw(net.minecraft.util.Mth.wrapDegrees(yaw));
        setYRot(net.minecraft.util.Mth.wrapDegrees(yaw));
        yBodyRot = yHeadRot = getYRot();
        setYHeadRot(getYRot());
    }

    @Override
    public boolean isBaby() { return citizenState != null && citizenState.age() == CitizenAge.CHILD; }

    @Override
    public void setBaby(boolean baby) {
        citizenState.setAge(baby ? CitizenAge.CHILD : CitizenAge.ADULT);
    }

    private void refreshAgeDimensions() {
        float scale = citizenState.age().scale();
        if (ageScale != scale) {
            ageScale = scale;
            refreshDimensions();
            if (!level().isClientSide) {
                var speed = getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed != null) speed.setBaseValue(isBaby() ? 0.3 : 0.25);
            }
        }
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_STATE, new CompoundTag());
        entityData.define(DATA_STANDING_ON_TRANSPORT, false);
        entityData.define(DATA_SHOPPING_VISUAL, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SHOPPING_VISUAL.equals(key)) shoppingVisual = ShoppingVisual.read(entityData.get(DATA_SHOPPING_VISUAL));
        if (DATA_STATE.equals(key) && level().isClientSide && citizenState != null) {
            citizenState.deserializeNBT(entityData.get(DATA_STATE));
            refreshAgeDimensions();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.merge(citizenState.serializeNBT());
        tag.put("Wallet", wallet.save());
        tag.put("Shopping", shopping.save());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        citizenState.deserializeNBT(tag);
        wallet.load(tag.getCompound("Wallet"));
        shopping.load(tag.getCompound("Shopping"));
        observedDay = Long.MIN_VALUE;
        if (!level().isClientSide) citizenState.loadout().migrateLegacyCoats();
        setPersistenceRequired();
        syncState();
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new CitizenBehaviorGoal(this));
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new CitizenNavigation(this, level);
    }

    @Override
    protected float tickHeadTurn(float yaw, float step) {
        if (citizenState != null && (citizenState.behavior().mode().moves() || routeMovement != null && routeMovement.hasDestination()
                || citizenState.behavior().mode() == CitizenBehaviorMode.STAND && citizenState.behavior().lookMode() == CitizenLookMode.BODY)) {
            return super.tickHeadTurn(yaw, step);
        }
        yBodyRot = getYRot();
        return 0;
    }

    private final com.rexhub.createapparel.commerce.Wallet wallet = new com.rexhub.createapparel.commerce.Wallet();
    private long observedDay = Long.MIN_VALUE;
    private java.util.UUID observedDistrict;
    public com.rexhub.createapparel.commerce.Wallet wallet() { return wallet; }
    private void payIncome(net.minecraft.server.level.ServerLevel server) {
        long day = Math.floorDiv(server.getDayTime(), 24000L);
        var id = citizenState.population().districtId();
        if (day == observedDay && java.util.Objects.equals(id, observedDistrict)) return;
        observedDay = day;
        observedDistrict = id;
        var manager = com.rexhub.createapparel.citizen.population.CitizenPopulationManager.get(server);
        var district = manager.data().district(id);
        wallet.currency(com.rexhub.createapparel.commerce.Currency.current());
        if (district == null) wallet.advance(day, 0, 0);
        else {
            var economy = manager.economy(district);
            if (wallet.advance(day, economy.income(), economy.cap())) shopping.income();
        }
    }
    private final com.rexhub.createapparel.commerce.CitizenShopping shopping = new com.rexhub.createapparel.commerce.CitizenShopping(this);
    public com.rexhub.createapparel.commerce.CitizenShopping shopping() { return shopping; }
    private boolean wasSeated;
    public boolean onCreateSeat() {
        return getRootVehicle() instanceof com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
    }

    @Override
    public void tick() {
        try (var diagnosticScope = com.rexhub.createapparel.citizen.population.CitizenSystemMetrics.measure(level(), "entityTick")) {
            if (!level().isClientSide) com.rexhub.createapparel.citizen.population.CitizenSystemMetrics.citizen(getUUID());
            if (!level().isClientSide) {
                payIncome((net.minecraft.server.level.ServerLevel) level());
                boolean seated = onCreateSeat();
                if (seated && (!wasSeated || intents.active() != null || routeMovement.hasDestination())) {
                    intents.playerOverride();
                    citizenState.fashion().clearDesire();
                    shopping.pause();
                    fashionController.removed();
                }
                wasSeated = seated;
                interaction.tick();
            }
            super.tick();
            if (!level().isClientSide && (interaction.active() || wasSeated)) {
                showShoppingVisual(ShoppingVisual.NONE);
                return;
            }
            if (!level().isClientSide) { intents.tick(); fashionController.tick(); }
            var behavior = citizenState.behavior();
            if (routeMovement.hasDestination()) return;
            if (behavior.mode() == CitizenBehaviorMode.STAND && behavior.lookMode() == CitizenLookMode.BODY) {
                if (!level().isClientSide && !isNoAi()) setYRot(yBodyRot);
            } else if (behavior.mode() == CitizenBehaviorMode.STAND && behavior.lookMode() == CitizenLookMode.HEAD) {
                yBodyRot = getYRot();
                yHeadRot = net.minecraft.util.Mth.rotateIfNecessary(yHeadRot, yBodyRot, getMaxHeadYRot());
            } else if (!behavior.mode().moves()) yBodyRot = yHeadRot = getYRot();
        }
    }

    @Override
    public void aiStep() {
        try (var diagnosticScope = com.rexhub.createapparel.citizen.population.CitizenSystemMetrics.measure("mobAiStep")) { super.aiStep(); }
    }

    @Override
    public void travel(net.minecraft.world.phys.Vec3 movement) {
        try (var diagnosticScope = com.rexhub.createapparel.citizen.population.CitizenSystemMetrics.measure("mobTravel")) {
            if (standingOnTransport()) {
                setDeltaMovement(getDeltaMovement().multiply(0, 1, 0));
                super.travel(net.minecraft.world.phys.Vec3.ZERO);
            } else super.travel(movement);
        }
    }

    @Override
    public void calculateEntityAnimation(boolean includeHeight) {
        if (standingOnTransport()) walkAnimation.update(0, 1);
        else super.calculateEntityAnimation(includeHeight);
    }

    @Override
    protected void pushEntities() {
        try (var diagnosticScope = com.rexhub.createapparel.citizen.population.CitizenSystemMetrics.measure("mobPushEntities")) { super.pushEntities(); }
    }
}
