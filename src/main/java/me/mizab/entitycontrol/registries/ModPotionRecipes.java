package me.mizab.entitycontrol.registries;

import me.mizab.entitycontrol.potion.ModPotions;
import net.fabricmc.fabric.api.registry.FabricPotionBrewingBuilder;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;

public class ModPotionRecipes {
    public static void registerPotionsRecipes() {
        FabricPotionBrewingBuilder.BUILD.register(builder -> builder.registerPotionRecipe(Potions.WATER, Ingredient.of(Items.ENDER_PEARL), ModPotions.DETERRENCE_POTION));
    }
}
