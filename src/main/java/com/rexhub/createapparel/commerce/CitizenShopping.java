package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.citizen.population.CitizenIntent;
import com.rexhub.createapparel.citizen.population.CitizenPopulationManager;
import com.rexhub.createapparel.citizen.route.CitizenActivityScheduler;
import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.fashion.FashionEvaluator;
import com.rexhub.createapparel.fashion.PurchasedRegisterRef;
import com.rexhub.createapparel.garment.GarmentItem;
import com.rexhub.createapparel.garment.GarmentSlot;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.stockTicker.PackageOrder;
import com.simibubi.create.content.logistics.stockTicker.StockTickerInteractionHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;
import java.util.*;

public final class CitizenShopping {
    private enum Step { IDLE, SAVING, DISPLAY, BROWSE, KEEPER, HANDOFF, DELIVERY }
    private final Citizen citizen;
    private Step step = Step.IDLE;
    private PurchasedRegisterRef source;
    private CompoundTag goods = new CompoundTag();
    private ItemStack payment = ItemStack.EMPTY;
    private int quantity, browse, elapsed, missing;
    private long goal;
    private UUID district;
    private String reason = "";
    private boolean resume, clothing;
    private long nextCheck;
    private final Delivery delivery = new Delivery();

    public CitizenShopping(Citizen citizen) { this.citizen = citizen; }
    public boolean paid() { return step == Step.DELIVERY; }
    public boolean busy() { return step != Step.IDLE && step != Step.SAVING; }
    public boolean idle() { return step == Step.IDLE; }
    public void income() {
        if (step != Step.SAVING) return;
        elapsed++;
        nextCheck = 0;
        int limit = ModConfigs.SERVER.economy.savingDays.get();
        if (elapsed > limit || elapsed == limit && !displayLoaded()) finish(false, "saving expired");
    }
    public String status() {
        return "stage=" + step + " wants=" + goods + " target=" + goal + " " + Currency.current().unit()
                + " days=" + elapsed + " " + delivery.status() + " failure=" + reason;
    }

    private ServerLevel level() { return (ServerLevel) citizen.level(); }

    private long cap() {
        var manager = CitizenPopulationManager.get(level());
        var district = manager.data().district(citizen.citizenState().population().districtId());
        return district == null ? 0 : manager.economy(district).cap();
    }

    public boolean canStart() {
        return idle() && !citizen.isNoAi() && !citizen.isPassenger() && !citizen.isLeashed() && !citizen.interaction().active()
                && citizen.intents().active() == null
                && !CitizenPopulationManager.get(level()).reserved(citizen.getUUID())
                && CitizenActivityScheduler.get(level()).state(citizen) != CitizenActivityScheduler.State.THROTTLED
                && level().getGameTime() >= citizen.citizenState().fashion().cooldownUntil();
    }

    @Nullable private LivingEntity keeper(Offer offer) {
        var pos = offer.ticker();
        if (offer.station(level()).isEmpty()) return null;
        for (var entity : level().getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(2), e -> e != citizen && e.isAlive() && e.isPassenger())) {
            if (Offer.neighborsLoaded(level(), entity.blockPosition())
                    && pos.equals(StockTickerInteractionHandler.getStockTickerPosition(entity))) return entity;
        }
        return null;
    }

    private boolean eligible(Offer offer) {
        if (offer.goods().isEmpty()) return false;
        for (var entry : offer.goods()) {
            if (entry.count < 1 || entry.stack.isEmpty()) return false;
            if (!(entry.stack.getItem() instanceof GarmentItem)) continue;
            var def = citizen.citizenState().loadout().definition(entry.stack).orElse(null);
            if (def == null || !FashionEvaluator.eligible(citizen, entry.stack, def.defaultSlot())) return false;
        }
        return true;
    }

    private double interest(Offer offer, long cost, FashionEvaluator.Demand demand) {
        double score = 1;
        long recommended = 0;
        boolean garment = false;
        for (var entry : offer.goods()) {
            if (!(entry.stack.getItem() instanceof GarmentItem)) continue;
            garment = true;
            var price = GarmentPrices.recommend(level(), entry.stack);
            if (price.isEmpty()) return 0;
            recommended = Math.addExact(recommended, (long) price.getAsInt() * entry.count);
            score *= FashionEvaluator.attractiveness(entry.stack, demand);
        }
        if (!garment) return 1;
        double premium = ShoppingDecision.premium(cost, recommended, ModConfigs.SERVER.economy.premiumExponent.get());
        return citizen.getRandom().nextDouble() < premium ? score : 0;
    }

    public boolean start() { return choose(null, null, null); }
    public boolean choose(@Nullable PurchasedRegisterRef origin, @Nullable ItemStack wanted, @Nullable GarmentSlot slot) {
        if (!canStart() || origin != null && citizen.citizenState().fashion().forceFashion()) return false;
        var currency = Currency.current();
        citizen.wallet().currency(currency);
        var candidates = origin == null ? Offer.nearby(level(), citizen.position(), 32) : new ArrayList<Offer>();
        if (origin != null) {
            var exact = origin.resolve(level());
            if (exact == null) return false;
            if (wanted != null && slot != null && level().getEntity(origin.displayId()) instanceof com.rexhub.createapparel.entity.Mannequin mannequin) {
                for (var line : Offer.from(mannequin)) {
                    if (line.source().line() == slot.ordinal() && ItemStack.isSameItemSameComponents(line.goods().get(0).stack, wanted)) {
                        exact = line;
                        break;
                    }
                }
            }
            if (exact.stocked(level()) && (wanted == null || exact.goods().stream().anyMatch(e -> ItemStack.isSameItemSameComponents(e.stack, wanted))))
                candidates.add(exact);
            else if (citizen.getRandom().nextDouble() < ModConfigs.COMMON.fashion.impulseChance.get())
                for (var alternative : Offer.nearby(level(), citizen.position(), 32))
                    if (alternative.source().network().equals(origin.network()) && alternative.goods().stream()
                            .anyMatch(e -> slot != null && FashionEvaluator.eligible(citizen, e.stack, slot))) candidates.add(alternative);
        }
        var demand = FashionEvaluator.demand(citizen);
        double total = 0;
        Offer selected = null;
        for (var offer : candidates) {
            long cost = currency.value(offer.payment(), offer.amount());
            if (cost <= 0 || !eligible(offer) || !offer.stocked(level()) || keeper(offer) == null) continue;
            double weight = interest(offer, cost, demand);
            total += weight;
            if (weight > 0 && citizen.getRandom().nextDouble() * total < weight) selected = offer;
        }
        if (selected == null) { reason = "no eligible offer"; return false; }
        long cost = currency.value(selected.payment(), selected.amount());
        long balance = citizen.wallet().balance();
        boolean garment = selected.containsGarment();
        if (cost > balance) {
            if (cost > cap() || !garment && citizen.getRandom().nextDouble() >= ModConfigs.SERVER.economy.savingChance.get()) return false;
        } else if (citizen.getRandom().nextDouble() >= ShoppingDecision.willingness(cost, balance)) {
            reason = "budget"; return false;
        }
        source = selected.source();
        clothing = garment;
        goods = OrderData.save(citizen.registryAccess(), selected.goods());
        payment = selected.payment().copy();
        quantity = selected.amount();
        goal = cost;
        district = citizen.citizenState().population().districtId();
        missing = elapsed = 0;
        if (cost > balance) { step = Step.SAVING; return true; }
        return visit();
    }

    private boolean visit() {
        step = Step.DISPLAY;
        if (move(Vec3.atBottomCenterOf(source.lastKnownPos()))) return true;
        finish(false, "display unreachable");
        return false;
    }

    boolean canApproach(BlockPos feet, BlockPos pos, Vec3 target, boolean allowTargetBlock) {
        var level = level();
        if (!Offer.loaded(level, feet) || !Offer.loaded(level, pos)) return false;
        var candidate = Vec3.atBottomCenterOf(feet);
        if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !level.noCollision(citizen, citizen.getBoundingBox().move(candidate.subtract(citizen.position())))) return false;
        var hit = level.clip(new ClipContext(candidate.add(0, citizen.getEyeHeight(), 0), target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, citizen));
        return hit.getType() == HitResult.Type.MISS || allowTargetBlock && hit.getBlockPos().equals(pos);
    }

    @Nullable
    private Vec3 approach(Vec3 point) {
        var pos = BlockPos.containing(point);
        if (!Offer.loaded(level(), pos)) return null;
        var center = Vec3.atCenterOf(pos);
        Vec3 best = null;
        double distance = Double.MAX_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var adjacent = pos.relative(side);
            for (int dy = 0; dy >= -1; dy--) {
                var feet = adjacent.offset(0, dy, 0);
                var candidate = Vec3.atBottomCenterOf(feet);
                double score = citizen.distanceToSqr(candidate);
                if (score >= distance || !canApproach(feet, pos, center, true)) continue;
                best = candidate;
                distance = score;
            }
        }
        return best;
    }

    public boolean move(Vec3 point) {
        return moveTo(approach(point));
    }

    boolean moveTo(@Nullable Vec3 target) {
        if (target == null || citizen.intents().active() != null) return false;
        var manager = CitizenPopulationManager.get(level());
        var district = manager.physicalDistrict(target);
        long now = level().getGameTime();
        return citizen.intents().request(new CitizenIntent(CitizenIntent.Source.FASHION, CitizenIntent.DestinationType.POSITION,
                target, district == null ? null : district.districtId(), now, now + ModConfigs.COMMON.populationIntentTimeout.get(), 0));
    }

    public void arrived() {
        if (step == Step.DISPLAY) {
            step = Step.BROWSE;
            browse = 20 + citizen.getRandom().nextInt(41);
        } else if (step == Step.KEEPER) {
            step = Step.HANDOFF;
            browse = ShoppingVisual.HANDOFF_TICKS;
            showList();
        }
    }

    private void showList() {
        boolean handoff = step == Step.HANDOFF;
        citizen.showShoppingVisual(ShoppingVisual.of(AllItems.SHOPPING_LIST.asStack(),
                handoff ? ShoppingVisual.Motion.HANDOFF : ShoppingVisual.Motion.CARRY,
                handoff ? level().getGameTime() + browse : 0));
    }

    private boolean matches(@Nullable Offer offer) {
        return offer != null && goods.equals(OrderData.save(citizen.registryAccess(), offer.goods())) && eligible(offer);
    }

    private void checkout() {
        var offer = source.resolve(level());
        var keeper = offer == null ? null : keeper(offer);
        if (offer == null || keeper == null || citizen.distanceToSqr(keeper) > 9 || !citizen.hasLineOfSight(keeper)
                || !matches(offer) || !ItemStack.isSameItemSameComponents(payment, offer.payment()) || quantity != offer.amount()
                || !offer.stocked(level())) { finish(false, "offer changed"); return; }
        if (!CitizenCheckout.order(citizen, offer, delivery)) { finish(false, "checkout refused"); return; }
        citizen.showShoppingVisual(ShoppingVisual.NONE);
        step = Step.DELIVERY;
    }

    public boolean permitsFashionIntent() {
        return !citizen.citizenState().fashion().forceFashion() || busy() && (paid() || !clothing);
    }

    public void enforceFashionLock() {
        if (!citizen.citizenState().fashion().forceFashion()) return;
        if (!idle() && !paid() && clothing) finish(false, "locked");
        else if (!busy() && citizen.intents().active() != null && citizen.intents().active().source() == CitizenIntent.Source.FASHION)
            citizen.intents().cancel();
    }

    public void pause() {
        citizen.showShoppingVisual(ShoppingVisual.NONE);
        if (busy() && !paid()) finish(false, "interrupted");
    }

    public void tick() {
        enforceFashionLock();
        if (idle()) return;
        if (citizen.isPassenger() || citizen.isNoAi() || citizen.isLeashed() || citizen.interaction().active()
                || CitizenActivityScheduler.get(level()).state(citizen) == CitizenActivityScheduler.State.THROTTLED) {
            citizen.showShoppingVisual(ShoppingVisual.NONE);
            return;
        }
        if (paid()) {
            if (delivery.tick(citizen, this)) finish(delivery.success(), delivery.failure());
            return;
        }
        if (step == Step.SAVING) {
            long now = level().getGameTime();
            if (now < nextCheck || citizen.intents().active() != null) return;
            nextCheck = now + 100 + citizen.getRandom().nextInt(40);
            savings();
            return;
        }
        if (resume) {
            resume = false;
            var offer = source.resolve(level());
            if (!matches(offer)) { finish(false, "display gone"); return; }
            if (step == Step.KEEPER || step == Step.HANDOFF) {
                var keeper = keeper(offer);
                if (keeper == null || !move(keeper.position())) { finish(false, "keeper unavailable"); return; }
                step = Step.KEEPER;
                showList();
            } else visit();
            return;
        }
        if (step == Step.HANDOFF || step == Step.KEEPER) {
            if (citizen.shoppingVisual().item().isEmpty()) showList();
            if (step == Step.HANDOFF) {
                if (--browse <= 0) checkout();
                return;
            }
        }
        if (step == Step.BROWSE) {
            var target = Vec3.atCenterOf(source.lastKnownPos());
            citizen.getLookControl().setLookAt(target.x, target.y, target.z);
            if (--browse > 0) return;
            var offer = source.resolve(level());
            var keeper = offer == null ? null : keeper(offer);
            if (keeper == null || !matches(offer) || citizen.distanceToSqr(target) > 9 || !move(keeper.position())) {
                finish(false, "keeper unavailable"); return;
            }
            step = Step.KEEPER;
            showList();
        } else if (citizen.intents().active() == null || citizen.intents().active().source() != CitizenIntent.Source.FASHION)
            finish(false, "route cancelled");
    }

    private int lastMissingDay = -1;
    private boolean displayLoaded() {
        var pos = source.lastKnownPos();
        if (!Offer.loaded(level(), pos)) return false;
        return !(level().getBlockEntity(pos) instanceof com.simibubi.create.content.logistics.tableCloth.TableClothBlockEntity cloth)
                || Offer.loaded(level(), pos.offset(cloth.requestData.targetOffset()));
    }

    private void savings() {
        if (!Objects.equals(district, citizen.citizenState().population().districtId())) { finish(false, "district changed"); return; }
        int limit = ModConfigs.SERVER.economy.savingDays.get();
        if (elapsed <= limit && displayLoaded()) checkSavedOffer();
        if (step == Step.SAVING && elapsed >= limit) finish(false, "saving expired");
    }

    private void checkSavedOffer() {
        var offer = source.resolve(level());
        if (!matches(offer)) { finish(false, "listing ended"); return; }
        var currency = Currency.current();
        citizen.wallet().currency(currency);
        goal = currency.value(offer.payment(), offer.amount());
        payment = offer.payment().copy();
        quantity = offer.amount();
        if (goal < 1 || goal > cap() && goal > citizen.wallet().balance()) { finish(false, "unaffordable"); return; }
        if (offer.stocked(level()) && keeper(offer) != null) {
            missing = 0;
            if (citizen.wallet().balance() >= goal) { visit(); return; }
        } else if (elapsed != lastMissingDay && Offer.loaded(level(), offer.ticker()) && Offer.neighborsLoaded(level(), offer.ticker())) {
            lastMissingDay = elapsed;
            if (++missing >= ModConfigs.SERVER.economy.missingDays.get()) finish(false, "out of stock");
        }
    }

    private void finish(boolean success, String result) {
        citizen.showShoppingVisual(ShoppingVisual.NONE);
        reason = result;
        step = Step.IDLE;
        resume = false;
        if (citizen.intents().active() != null && citizen.intents().active().source() == CitizenIntent.Source.FASHION) citizen.intents().cancel();
        var fashion = citizen.citizenState().fashion();
        fashion.clearDesire();
        var config = ModConfigs.COMMON.fashion;
        fashion.cooldown(level().getGameTime() + (success ? config.purchaseCooldown.get() : config.failureCooldown.get()));
        source = null;
        goods = new CompoundTag();
        goal = 0;
        elapsed = 0;
        lastMissingDay = -1;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("Failure", reason);
        if (source == null) return tag;
        tag.put("Origin", source.save());
        tag.put("Goods", goods.copy());
        tag.putString("Step", step.name());
        tag.put("Payment", payment.saveOptional(citizen.registryAccess()));
        tag.putInt("Quantity", quantity);
        tag.putLong("Goal", goal);
        tag.putInt("Elapsed", elapsed);
        tag.putInt("Missing", missing);
        tag.putInt("MissingDay", lastMissingDay);
        if (district != null) tag.putUUID("District", district);
        if (paid()) tag.put("Delivery", delivery.save(citizen.registryAccess()));
        return tag;
    }

    public void load(CompoundTag tag) {
        citizen.showShoppingVisual(ShoppingVisual.NONE);
        nextCheck = 0;
        reason = tag.getString("Failure");
        step = Step.IDLE;
        source = PurchasedRegisterRef.load(tag.getCompound("Origin"));
        if (source == null) return;
        try { step = Step.valueOf(tag.getString("Step")); }
        catch (IllegalArgumentException ignored) { return; }
        goods = tag.getCompound("Goods").copy();
        clothing = OrderData.read(citizen.registryAccess(), goods).stacks().stream().anyMatch(entry -> entry.stack.getItem() instanceof GarmentItem);
        payment = ItemStack.parseOptional(citizen.registryAccess(), tag.getCompound("Payment"));
        quantity = tag.getInt("Quantity");
        goal = tag.getLong("Goal");
        elapsed = tag.getInt("Elapsed");
        missing = tag.getInt("Missing");
        lastMissingDay = tag.getInt("MissingDay");
        district = tag.hasUUID("District") ? tag.getUUID("District") : null;
        if (paid()) delivery.load(citizen, tag.getCompound("Delivery"));
        resume = busy() && !paid();
    }

    public void dying() {
        citizen.showShoppingVisual(ShoppingVisual.NONE);
        if (paid()) delivery.clear();
    }
}
