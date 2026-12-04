package me.mizab.entitycontrol.mixin;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "canBeHitByProjectile", at = @At("HEAD"), cancellable = true)
    private void entityControl$ignoreProjectiles(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isControlling(this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isAttackable", at = @At("HEAD"), cancellable = true)
    private void entityControl$notAttackable(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isControlling(this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isIgnoringBlockTriggers", at = @At("HEAD"), cancellable = true)
    private void entityControl$ignoreBlockTriggers(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isControlling(this)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void entityControl$disablePush(Entity other, CallbackInfo ci) {
        if (EntityControl.isControlling(this) || EntityControl.isControlling(other)) {
            ci.cancel();
        }
    }

    @Inject(method = "canUsePortal", at = @At("HEAD"), cancellable = true)
    private void entityControl$blockControllerPortal(boolean allowVehicles, CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isControlling(this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isCurrentlyGlowing", at = @At("HEAD"), cancellable = true)
    private void entityControl$glowWhenPossessed(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isTargetEntity((Entity) (Object) this)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void entityControl$redGlowOutline(CallbackInfoReturnable<Integer> cir) {
        if (EntityControl.isTargetEntity((Entity) (Object) this)) {
            cir.setReturnValue(0xFF5555);
        }
    }
}
