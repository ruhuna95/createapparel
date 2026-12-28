package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.garment.GarmentItem;
import com.rexhub.createapparel.recipe.RecipeCacheReloadListener;
import com.rexhub.createapparel.recipe.SewingRecipe;
import com.rexhub.createapparel.recipe.WeavingRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.BuiltInRegistries;

import java.math.BigDecimal;
import java.util.*;

public final class GarmentPrices {
    static final Map<String, Double> DEFAULTS = Map.ofEntries(
            Map.entry("synthetic", .5), Map.entry("hemp", .75), Map.entry("cotton", 1.0),
            Map.entry("linen", 1.5), Map.entry("wool", 1.5), Map.entry("leather", 2.0), Map.entry("silk", 3.0),
            Map.entry("iron_nugget", .125), Map.entry("silver_accessory_nuggets", .125), Map.entry("gold_nugget", .25),
            Map.entry("ruby", .25), Map.entry("sapphire", .5), Map.entry("pearl", .5), Map.entry("amethyst", .75),
            Map.entry("emerald", 1.0), Map.entry("diamond", 6.0), Map.entry("glass_pane", .125),
            Map.entry("black_stained_glass_pane", .25), Map.entry("dye", .25), Map.entry("clock", 9.25),
            Map.entry("precision_mechanism", 5.25));
    static final Map<String, Integer> MULTIPLIERS = Map.of("sewing", 2, "metal", 4, "glasses", 3, "watch", 2);
    private static final Map<RecipeManager, GarmentPrices> CACHE = new WeakHashMap<>();
    private final Object generation = RecipeCacheReloadListener.generation();
    private final Map<String, Bill> bills = new HashMap<>();

    record Bill(Map<String, Integer> inputs, String category, int output) {
        BigDecimal total(Map<String, Double> prices, Map<String, Integer> factors) {
            BigDecimal cost = BigDecimal.ZERO;
            for (var entry : inputs.entrySet()) {
                String key = entry.getKey();
                boolean thread = key.startsWith("thread/");
                var value = BigDecimal.valueOf(prices.get(thread ? key.substring(7) : key));
                if (thread) value = value.divide(BigDecimal.valueOf(WeavingRecipe.REQUIRED_INPUT_COUNT));
                cost = cost.add(value.multiply(BigDecimal.valueOf(entry.getValue())));
            }
            return cost.multiply(BigDecimal.valueOf(factors.get(category)));
        }
    }

    public static synchronized OptionalInt recommend(Level level, ItemStack stack) {
        var manager = level.getRecipeManager();
        var index = CACHE.get(manager);
        if (index == null || index.generation != RecipeCacheReloadListener.generation()) {
            index = new GarmentPrices(level);
            CACHE.put(manager, index);
        }
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        var bill = index.bills.get(id + "/" + variant(stack));
        if (bill == null) return OptionalInt.empty();
        var config = ModConfigs.SERVER.economy;
        var costs = new HashMap<String, Double>();
        var factors = new HashMap<String, Integer>();
        config.costs.forEach((k, v) -> costs.put(k, v.get()));
        config.multipliers.forEach((k, v) -> factors.put(k, v.get()));
        try {
            return OptionalInt.of(Currency.current().price(bill.total(costs, factors), bill.output));
        } catch (ArithmeticException | IllegalArgumentException e) {
            return OptionalInt.empty();
        }
    }

    static String category(String name) {
        return switch (name) {
            case "necklace", "bracelet" -> "metal";
            case "glasses", "sunglasses" -> "glasses";
            case "watch" -> "watch";
            default -> "sewing";
        };
    }

    private static String variant(ItemStack stack) {
        var metal = com.rexhub.createapparel.item.ItemData.readOrEmpty(stack).getCompound("MetalAccessoryData");
        if (!metal.isEmpty()) return metal.getString("metal_color") + "/" + metal.getString("gem");
        var data = com.rexhub.createapparel.item.ItemData.readOrEmpty(stack).getCompound("GarmentData");
        return data == null ? "" : data.getString("material");
    }

    static String material(String key) {
        String name = key.substring(Math.max(key.lastIndexOf('/'), key.lastIndexOf(':')) + 1);
        return name.endsWith("_dye") ? "dye" : name;
    }

    record Formula(String recipe, String product, int count, List<String> ingredients) {}

    private GarmentPrices(Level level) {
        var sewing = new java.util.TreeMap<net.minecraft.resources.ResourceLocation, SewingRecipe>();
        var producers = new HashMap<String, List<net.minecraft.world.item.crafting.RecipeHolder<?>>>();
        var bases = new ArrayList<Formula>();
        var garments = new ArrayList<Formula>();
        var problems = new LinkedHashSet<String>();
        for (var recipe : level.getRecipeManager().getRecipes()) {
            if (recipe.value() instanceof SewingRecipe stitch) {
                sewing.put(recipe.id(), stitch);
                continue;
            }
            if (!recipe.id().getNamespace().equals("createapparel")) continue;
            ItemStack output = recipe.value().getResultItem(level.registryAccess());
            var id = BuiltInRegistries.ITEM.getKey(output.getItem());
            if (id == null || !id.getNamespace().equals("createapparel")) continue;
            if (output.getItem() instanceof GarmentItem) {
                if (!category(id.getPath()).equals("sewing"))
                    garments.add(formula(recipe, id + "/" + variant(output), output.getCount()));
            } else {
                producers.computeIfAbsent(id.toString(), ignored -> new ArrayList<>()).add(recipe);
            }
        }
        var needed = new ArrayDeque<String>();
        for (var garment : garments) needed.addAll(garment.ingredients);
        while (!needed.isEmpty()) {
            String input = needed.removeFirst();
            var recipes = producers.remove(input);
            if (recipes == null || DEFAULTS.containsKey(material(input))) continue;
            for (var recipe : recipes) {
                var base = formula(recipe, input, recipe.value().getResultItem(level.registryAccess()).getCount());
                bases.add(base);
                needed.addAll(base.ingredients);
            }
        }
        bills.putAll(resolve(bases, garments, problems));
        sewing.forEach((id, recipe) -> addSewing(id, recipe, problems));
        for (var problem : problems)
            com.mojang.logging.LogUtils.getLogger().warn("Cannot resolve garment price for {}", problem);
    }

    private static Formula formula(net.minecraft.world.item.crafting.RecipeHolder<?> recipe, String product, int count) {
        var inputs = new ArrayList<String>();
        for (var ingredient : recipe.value().getIngredients()) {
            if (ingredient == net.minecraft.world.item.crafting.Ingredient.EMPTY) continue;
            var json = net.minecraft.world.item.crafting.Ingredient.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, ingredient).getOrThrow();
            var obj = json.isJsonObject() ? json.getAsJsonObject() : null;
            if (obj != null && obj.has("tag")) inputs.add(obj.get("tag").getAsString());
            else if (obj != null && obj.has("item")) inputs.add(obj.get("item").getAsString());
            else inputs.add(json.toString());
        }
        return new Formula(recipe.id().toString(), product, count, inputs);
    }

    private void addSewing(net.minecraft.resources.ResourceLocation id, SewingRecipe sewing, Set<String> problems) {
        var threads = sewing.threadTags().stream().map(t -> material(t.location().toString())).sorted().toList();
        for (var tag : sewing.fabricTags()) {
            String fabric = material(tag.location().toString());
            String thread = fabric.equals("leather") ? "synthetic" : fabric;
            if (!threads.contains("threads") && !threads.contains(thread))
                thread = threads.stream().filter(DEFAULTS::containsKey).findFirst().orElse("");
            if (thread.isEmpty() || !DEFAULTS.containsKey(fabric)) {
                problems.add(id + " fabric=" + tag.location() + " threads=" + sewing.threadTags());
                continue;
            }
            bills.putIfAbsent(sewing.getResultId() + "/" + fabric,
                    new Bill(Map.of(fabric, sewing.getFabricCount(), "thread/" + thread, sewing.getThreadCount()), "sewing", 1));
        }
    }

    static Map<String, Bill> resolve(List<Formula> bases, List<Formula> garments, Set<String> problems) {
        var byProduct = new TreeMap<String, List<Formula>>();
        bases.stream().sorted(Comparator.comparing(Formula::recipe)).forEach(base ->
                byProduct.computeIfAbsent(base.product, ignored -> new ArrayList<>()).add(base));
        var resolved = new HashMap<String, Bill>();
        var visiting = new LinkedHashSet<String>();
        for (String product : byProduct.keySet())
            resolveBase(product, byProduct, resolved, visiting, problems);

        var result = new HashMap<String, Bill>();
        garments.stream().sorted(Comparator.comparing(Formula::recipe)).forEach(formula -> {
            var category = category(material(formula.product.split("/", 2)[0]));
            expand(formula, category, resolved, problems).ifPresent(bill -> result.putIfAbsent(formula.product, bill));
        });
        return result;
    }

    private static void resolveBase(String product, Map<String, List<Formula>> bases, Map<String, Bill> resolved,
                                    Set<String> visiting, Set<String> problems) {
        if (resolved.containsKey(product)) return;
        visiting.add(product);
        for (var formula : bases.get(product)) {
            for (String input : new LinkedHashSet<>(formula.ingredients)) {
                if (visiting.contains(input)) problems.add(formula.recipe + " cycle " + visiting + " -> " + input);
                else if (bases.containsKey(input)) resolveBase(input, bases, resolved, visiting, problems);
            }
            var bill = expand(formula, "base", resolved, problems);
            if (bill.isPresent()) {
                resolved.put(product, bill.get());
                break;
            }
        }
        visiting.remove(product);
    }

    // Keep fractional intermediate yields exact until Currency applies its scale and rounds once.
    private static Optional<Bill> expand(Formula formula, String category, Map<String, Bill> bases, Set<String> problems) {
        var inputs = new TreeMap<String, Integer>();
        int denominator = 1;
        boolean valid = true;
        try {
            for (String input : formula.ingredients) {
                var base = bases.get(input);
                if (base == null) {
                    String key = material(input);
                    if (DEFAULTS.containsKey(key)) inputs.merge(key, denominator, Math::addExact);
                    else {
                        problems.add(formula.recipe + " ingredient=" + input);
                        valid = false;
                    }
                    continue;
                }
                int gcd = java.math.BigInteger.valueOf(denominator).gcd(java.math.BigInteger.valueOf(base.output)).intValueExact();
                int multiplier = base.output / gcd;
                if (multiplier > 1) inputs.replaceAll((k, v) -> Math.multiplyExact(v, multiplier));
                denominator = Math.multiplyExact(denominator, multiplier);
                for (var entry : base.inputs.entrySet())
                    inputs.merge(entry.getKey(), Math.multiplyExact(entry.getValue(), denominator / base.output), Math::addExact);
            }
            if (valid && !inputs.isEmpty() && formula.count > 0)
                return Optional.of(new Bill(inputs, category, Math.multiplyExact(denominator, formula.count)));
        } catch (ArithmeticException overflow) {
            problems.add(formula.recipe + " overflow " + formula.ingredients);
        }
        if (valid && (inputs.isEmpty() || formula.count <= 0)) problems.add(formula.recipe + " invalid " + formula.ingredients);
        return Optional.empty();
    }
}
