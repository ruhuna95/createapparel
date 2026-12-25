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
        var bases = new ArrayList<Formula>();
        var garments = new ArrayList<Formula>();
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
                var inputs = new ArrayList<String>();
                if (recipe.has("key")) {
                    for (var line : recipe.getAsJsonArray("pattern")) {
                        for (char ch : line.getAsString().toCharArray()) if (ch != ' ')
                            inputs.add(recipe.getAsJsonObject("key").getAsJsonObject("" + ch).get("item").getAsString());
                    }
                } else for (var input : recipe.getAsJsonArray("ingredients")) {
                    var element = input.getAsJsonObject();
                    inputs.add(element.get(element.has("tag") ? "tag" : "item").getAsString());
                }
                String product = obj.get("item").getAsString();
                boolean base = name.endsWith("_base");
                (base ? bases : garments).add(new Formula(id, base ? product : product + "/" + id,
                        obj.has("count") ? obj.get("count").getAsInt() : 1, inputs));
            }
        }
        var problems = new LinkedHashSet<String>();
        var bills = resolve(bases, garments, problems);
        Collections.reverse(bases);
        Collections.reverse(garments);
        assertEquals(bills, resolve(bases, garments, problems));
        assertTrue(problems.isEmpty(), problems::toString);
        for (var garment : garments) {
            var bill = bills.get(garment.product());
            assertNotNull(bill, garment.recipe());
            row(rows, garment.recipe(), material(garment.product().split("/", 2)[0]), bill);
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

    @Test void nestedBatchesAreExactAndBrokenBranchesAreDiagnosed() {
        var bases = List.of(new Formula("z", "link_base", 3, List.of("gold_nugget")),
                new Formula("a", "chain_base", 2, List.of("link_base", "iron_nugget")),
                new Formula("loop_a", "a_base", 1, List.of("b_base")),
                new Formula("loop_b", "b_base", 1, List.of("a_base")));
        var problems = new LinkedHashSet<String>();
        var bills = resolve(bases, List.of(
                new Formula("good", "necklace", 1, List.of("chain_base", "diamond")),
                new Formula("cycle", "bracelet", 1, List.of("a_base")),
                new Formula("unknown", "watch", 1, List.of("clock", "mod:missing"))), problems);
        assertEquals(Set.of("necklace"), bills.keySet());
        var bill = bills.get("necklace");
        assertEquals(6, bill.output());
        assertEquals(Map.of("gold_nugget", 1, "iron_nugget", 3, "diamond", 6), bill.inputs());
        assertEquals(196, new Currency("Spur", 8).price(bill.total(DEFAULTS, MULTIPLIERS), bill.output()));
        assertTrue(problems.stream().anyMatch(s -> s.contains("cycle") && s.contains("a_base") && s.contains("b_base")));
        assertTrue(problems.stream().anyMatch(s -> s.contains("unknown") && s.contains("mod:missing")));
    }
}
