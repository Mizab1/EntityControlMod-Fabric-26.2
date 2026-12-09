package me.mizab.entitycontrol.mixin;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void entityControl$notPickable(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isControlling(this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "touch", at = @At("HEAD"), cancellable = true)
    private void entityControl$skipClientTouchWhenControlled(Entity entity, CallbackInfo ci) {
        Player player = (Player) (Object) this;
        if (player.level().isClientSide() && EntityControl.isTargetEntity(player)) {
            ci.cancel();
        }
    }

    @Inject(method = "canSimulateMovement", at = @At("HEAD"), cancellable = true)
    private void entityControl$disableServerPhysicsOnTarget(CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (!player.level().isClientSide() && EntityControl.isTarget(player.getUUID())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isEffectiveAi", at = @At("HEAD"), cancellable = true)
    private void entityControl$disableServerAiOnTarget(CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (!player.level().isClientSide() && EntityControl.isTarget(player.getUUID())) {
            cir.setReturnValue(false);
        }
    }
}
