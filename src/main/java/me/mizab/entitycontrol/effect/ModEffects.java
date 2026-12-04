package me.mizab.entitycontrol.effect;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

public class ModEffects {
    public static final Holder<MobEffect> DETERRENCE = registerMobEffects(new DeterrenceEffect(MobEffectCategory.HARMFUL, 0x456121));

    private static Holder<MobEffect> registerMobEffects(MobEffect effect) {
        return Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, EntityControl.id("deterrence"), effect);
    }
    public static void registerEffects() {
        EntityControl.LOGGER.info("Registering Mob Effects");
    }
}
