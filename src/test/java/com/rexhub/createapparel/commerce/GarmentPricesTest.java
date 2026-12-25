package com.rexhub.createapparel.commerce;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static com.rexhub.createapparel.commerce.GarmentPrices.*;
import static org.junit.jupiter.api.Assertions.*;

class GarmentPricesTest {
    @Test void reportEveryRecipeAndVariant() throws Exception {
        var root = Path.of("src/generated/resources/data/createapparel/recipes");
        var rows = new ArrayList<String>();
        rows.add("recipe\tmaterial\tinputs\tfactor\toutput\tbase\temerald\tspur");
        var bases = new HashMap<String, Map<String, Integer>>();
        try (var files = Files.walk(root)) {
            for (var path : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                var recipe = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                String id = root.relativize(path).toString();
                if (recipe.has("fabric")) {
                    var fabric = recipe.getAsJsonObject("fabric");
                    for (var tag : fabric.getAsJsonArray("tag")) {
                        String name = material(tag.getAsString());
                        var bill = new Bill(Map.of(name, fabric.get("count").getAsInt(),
                                "thread/" + (name.equals("leather") ? "synthetic" : name),
                                recipe.getAsJsonObject("thread").get("count").getAsInt()), "sewing", 1);
                        row(rows, id, name, bill);
                    }
                    continue;
                }
                var result = recipe.has("results") ? recipe.getAsJsonArray("results").get(0) : recipe.get("result");
                if (result == null || !result.isJsonObject() || !result.getAsJsonObject().has("item")) continue;
                var obj = result.getAsJsonObject();
                String name = material(obj.get("item").getAsString());
                if (category(name).equals("sewing") && !name.matches(".*_(bracelet|necklace)_base")) continue;
                var inputs = new TreeMap<String, Integer>();
                if (recipe.has("key")) {
                    for (var line : recipe.getAsJsonArray("pattern")) {
                        for (char ch : line.getAsString().toCharArray()) if (ch != ' ')
                            inputs.merge(material(recipe.getAsJsonObject("key").getAsJsonObject("" + ch).get("item").getAsString()), 1, Integer::sum);
                    }
                } else for (var input : recipe.getAsJsonArray("ingredients")) {
                    var element = input.getAsJsonObject();
                    String key = material(element.get(element.has("tag") ? "tag" : "item").getAsString());
                    if (bases.containsKey(key)) bases.get(key).forEach((k,v) -> inputs.merge(k, v, Integer::sum));
                    else inputs.merge(key, 1, Integer::sum);
                }
                if (name.endsWith("_base")) bases.put(name, inputs);
                else row(rows, id, name, new Bill(inputs, category(name), obj.has("count") ? obj.get("count").getAsInt() : 1));
            }
        }
        Files.write(Path.of("build/commerce-prices.tsv"), rows);
        assertTrue(rows.size() > 500);
    }

    private static void row(List<String> rows, String id, String name, Bill bill) {
        var total = bill.total(DEFAULTS, MULTIPLIERS);
        int emerald = new Currency("minecraft:emerald", 1).price(total, bill.output());
        int spur = new Currency("Spur", 8).price(total, bill.output());
        if (name.equals("glasses")) assertEquals(15, spur);
        if (name.equals("watch")) assertEquals(240, spur);
        rows.add(String.join("\t", id, name, new TreeMap<>(bill.inputs()).toString(), MULTIPLIERS.get(bill.category()).toString(),
                "" + bill.output(), total.divide(java.math.BigDecimal.valueOf(bill.output())).toPlainString(), "" + emerald, "" + spur));
    }
}
