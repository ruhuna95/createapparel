package com.rexhub.createapparel.recipe;

import com.rexhub.createapparel.commerce.SalesDisplay;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

public final class DisplayResetRecipe extends CustomRecipe {
    public DisplayResetRecipe(CraftingBookCategory category) { super(category); }

    public static ItemStack input(net.minecraft.world.item.crafting.RecipeInput inventory) {
        var input = ItemStack.EMPTY;
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.isEmpty()) continue;
            if (!input.isEmpty() || !SalesDisplay.equipment(stack) || !SalesDisplay.registered(stack)) return ItemStack.EMPTY;
            input = stack;
        }
        return input;
    }

    @Override public boolean matches(net.minecraft.world.item.crafting.CraftingInput inventory, Level level) { return !input(inventory).isEmpty(); }

    @Override public ItemStack assemble(net.minecraft.world.item.crafting.CraftingInput inventory, net.minecraft.core.HolderLookup.Provider registries) {
        var stack = input(inventory);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        var result = stack.copyWithCount(1);
        com.rexhub.createapparel.item.ItemData.update(result, tag -> tag.remove(SalesDisplay.KEY));
        return result;
    }

    @Override public boolean canCraftInDimensions(int width, int height) { return width > 0 && height > 0; }
    @Override public RecipeSerializer<?> getSerializer() { return ModRecipeTypes.DISPLAY_RESET.get(); }
}
