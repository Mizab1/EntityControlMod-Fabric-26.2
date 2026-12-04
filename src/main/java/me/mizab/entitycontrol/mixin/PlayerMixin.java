package me.mizab.entitycontrol.mixin;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void entityControl$notPickable(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isControlling(this)) {
            cir.setReturnValue(false);
        }
    }
}
