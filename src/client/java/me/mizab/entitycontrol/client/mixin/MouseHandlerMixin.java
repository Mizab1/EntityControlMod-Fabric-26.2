package me.mizab.entitycontrol.client.mixin;

import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void entityControl$cancelMouseButton(long handle, MouseButtonInfo rawButtonInfo, int action, CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked()) {
            ci.cancel();
        }
    }

    @Inject(method = "onButton", at = @At("TAIL"))
    private void entityControl$flushControllerMouseInput(long handle, MouseButtonInfo rawButtonInfo, int action, CallbackInfo ci) {
        EntityControlClient.flushControllerInputOnEvent();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void entityControl$cancelMouseScroll(long handle, double xoffset, double yoffset, CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked()) {
            ci.cancel();
        }
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void entityControl$cancelMousePlayer(double mousea, CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked()) {
            ci.cancel();
        }
    }
}
