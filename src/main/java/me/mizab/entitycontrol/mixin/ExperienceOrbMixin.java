package me.mizab.entitycontrol.mixin;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void entityControl$blockControllerXpPickup(Player player, CallbackInfo ci) {
        if (EntityControl.isControlling(player)) {
            ci.cancel();
        }
    }
}
