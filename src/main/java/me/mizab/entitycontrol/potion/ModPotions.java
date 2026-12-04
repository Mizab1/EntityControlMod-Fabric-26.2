package me.mizab.entitycontrol.potion;

import me.mizab.entitycontrol.EntityControl;
import me.mizab.entitycontrol.effect.ModEffects;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.alchemy.Potion;

public class ModPotions {
    public static final Holder<Potion> DETERRENCE_POTION = registerPotion(new Potion("deterrence_potion", new MobEffectInstance(ModEffects.DETERRENCE, 100, 0)));

    private static Holder<Potion> registerPotion(Potion potion) {
        return Registry.registerForHolder(BuiltInRegistries.POTION, EntityControl.id("deterrence_potion"), potion);
    };

    public static void registerPotions() {
        EntityControl.LOGGER.info("Registering potions for" + EntityControl.ID);
    }
}
