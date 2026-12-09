package me.mizab.entitycontrol.client.mixin;

import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void entityControl$suppressControllerAttack(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControlClient.isControlling()) {
            EntityControlClient.handleControllerStartAttack();
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void entityControl$suppressControllerContinueAttack(boolean leftClick, CallbackInfo ci) {
        if (EntityControlClient.isControlling()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void entityControl$suppressControllerUseItem(CallbackInfo ci) {
        if (EntityControlClient.isControlling()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"), cancellable = true)
    private void entityControl$suppressVictimKeybinds(CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked()) {
            ci.cancel();
        }
    }
}
