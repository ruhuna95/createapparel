package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.config.ModConfigs;
import com.rexhub.createapparel.recipe.RecipeCacheReloadListener;
import com.rexhub.createapparel.recipe.SewingRecipe;
import com.rexhub.createapparel.recipe.WeavingRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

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
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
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
        var metal = stack.getTagElement("MetalAccessoryData");
        if (metal != null) return metal.getString("metal_color") + "/" + metal.getString("gem");
        var data = stack.getTagElement("GarmentData");
        return data == null ? "" : data.getString("material");
    }

    static String material(String key) {
        String name = key.substring(Math.max(key.lastIndexOf('/'), key.lastIndexOf(':')) + 1);
        return name.endsWith("_dye") ? "dye" : name;
    }

    private GarmentPrices(Level level) {
        var recipes = level.getRecipeManager().getRecipes().stream()
                .filter(r -> r.getId().getNamespace().equals("createapparel") || r instanceof SewingRecipe)
                .sorted(Comparator.comparing(Recipe::getId)).toList();
        var bases = new HashMap<String, Map<String, Integer>>();
        for (var recipe : recipes) {
            if (recipe instanceof SewingRecipe sewing) {
                for (var tag : sewing.fabricTags()) {
                    String fabric = material(tag.location().toString());
                    if (!DEFAULTS.containsKey(fabric)) continue;
                    String thread = fabric.equals("leather") ? "synthetic" : fabric;
                    var threads = sewing.threadTags().stream().map(t -> material(t.location().toString())).sorted().toList();
                    if (!threads.contains("threads") && !threads.contains(thread))
                        thread = threads.stream().filter(DEFAULTS::containsKey).findFirst().orElse("");
                    if (!thread.isEmpty()) bills.putIfAbsent(sewing.getResultId() + "/" + fabric,
                            new Bill(Map.of(fabric, sewing.getFabricCount(), "thread/" + thread, sewing.getThreadCount()), "sewing", 1));
                }
                continue;
            }
            ItemStack output = recipe.getResultItem(level.registryAccess());
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(output.getItem());
            if (id == null || !id.getNamespace().equals("createapparel")) continue;
            var type = category(id.getPath());
            boolean base = id.getPath().endsWith("_base");
            if (!base && type.equals("sewing")) continue;
            var inputs = new TreeMap<String, Integer>();
            for (var ingredient : recipe.getIngredients()) {
                if (ingredient == net.minecraft.world.item.crafting.Ingredient.EMPTY) continue;
                var json = ingredient.toJson();
                if (!json.isJsonObject()) { inputs.clear(); break; }
                var obj = json.getAsJsonObject();
                var key = obj.has("tag") ? obj.get("tag") : obj.get("item");
                if (key == null) { inputs.clear(); break; }
                var name = material(key.getAsString());
                if (DEFAULTS.containsKey(name)) inputs.merge(name, 1, Integer::sum);
                else if (bases.containsKey(name)) bases.get(name).forEach((k,v) -> inputs.merge(k, v, Integer::sum));
                else { inputs.clear(); break; }
            }
            if (inputs.isEmpty()) continue;
            if (base && output.getCount() == 1) bases.putIfAbsent(id.getPath(), inputs);
            else if (!base) bills.putIfAbsent(id + "/" + variant(output), new Bill(inputs, type, output.getCount()));
        }
    }
}
