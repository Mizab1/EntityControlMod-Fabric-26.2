package me.mizab.entitycontrol.mixin;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void entityControl$blockControllerArrowPickup(Player player, CallbackInfo ci) {
        if (EntityControl.isControlling(player)) {
            ci.cancel();
        }
    }
}
