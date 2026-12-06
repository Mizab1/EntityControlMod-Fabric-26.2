package me.mizab.entitycontrol.client.mixin;

import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void entityControl$overridePossessedInput(CallbackInfo ci) {
        if (!EntityControlClient.isVictimInputLocked()) {
            return;
        }
        float fwd = EntityControlClient.possessedFwd;
        float strafe = EntityControlClient.possessedStrafe;
        int flags = EntityControlClient.possessedInputFlags;
        this.keyPresses = new Input(
                fwd > 0.0F,
                fwd < 0.0F,
                strafe > 0.0F,
                strafe < 0.0F,
                (flags & 1) != 0,
                (flags & 2) != 0,
                (flags & 4) != 0
        );
        this.moveVector = new Vec2(strafe, fwd).normalized();
    }
}
