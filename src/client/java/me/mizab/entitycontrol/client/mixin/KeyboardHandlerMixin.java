package me.mizab.entitycontrol.client.mixin;

import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void entityControl$cancelKeyPress(long handle, int action, KeyEvent event, CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked()) {
            ci.cancel();
        }
    }

    @Inject(method = "keyPress", at = @At("TAIL"))
    private void entityControl$flushControllerKeyInput(long handle, int action, KeyEvent event, CallbackInfo ci) {
        EntityControlClient.flushControllerInputOnEvent();
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void entityControl$cancelCharTyped(long handle, CharacterEvent event, CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked()) {
            ci.cancel();
        }
    }
}
