package me.mizab.entitycontrol.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.authlib.GameProfile;
import me.mizab.entitycontrol.client.EntityControlClient;
import me.mizab.entitycontrol.network.payload.ControllerMovePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces LocalPlayer physics on a possessed victim with smooth InterpolationHandler updates
 * so the victim renders the controller's movement smoothly without fighting local physics.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin extends AbstractClientPlayer {
    @Shadow
    private boolean crouching;
    @Shadow
    public float yBob;
    @Shadow
    public float xBob;
    @Shadow
    public float yBobO;
    @Shadow
    public float xBobO;

    protected LocalPlayerMixin(ClientLevel level, GameProfile profile) {
        super(level, profile);
    }

    @Override
    protected boolean isLocalClientAuthoritative() {
        return !EntityControlClient.isVictimInputLocked() && super.isLocalClientAuthoritative();
    }

    @Override
    public boolean canSimulateMovement() {
        return !EntityControlClient.isVictimInputLocked() && super.canSimulateMovement();
    }

    @Override
    public boolean isEffectiveAi() {
        return !EntityControlClient.isVictimInputLocked() && super.isEffectiveAi();
    }

    @Inject(method = "isShiftKeyDown", at = @At("HEAD"), cancellable = true)
    private void entityControl$syncPossessedShiftState(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControlClient.isVictimInputLocked()) {
            cir.setReturnValue((EntityControlClient.possessedStateFlags & ControllerMovePayload.FLAG_SHIFT_KEY_DOWN) != 0);
        }
    }

    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void entityControl$interpolatePossessedVictim(CallbackInfo ci) {
        if (!EntityControlClient.isVictimInputLocked()) {
            return;
        }

        if (this.isInterpolating()) {
            // Preserve smooth camera look while InterpolationHandler advances only position.
            float savedYaw = this.getYRot();
            float savedPitch = this.getXRot();
            float savedYRotO = this.yRotO;
            float savedXRotO = this.xRotO;
            this.getInterpolation().interpolate();
            this.setYRot(savedYaw);
            this.setXRot(savedPitch);
            this.yRotO = savedYRotO;
            this.xRotO = savedXRotO;
        }
        if (this.lerpHeadSteps > 0) {
            this.lerpHeadRotationStep(this.lerpHeadSteps, this.lerpYHeadRot);
            this.lerpHeadSteps--;
        }

        this.getInventory().tick();
        this.yBobO = this.yBob;
        this.xBobO = this.xBob;
        this.xBob += (this.getXRot() - this.xBob) * 0.5F;
        this.yBob += (this.getYRot() - this.yBob) * 0.5F;

        this.crouching = (EntityControlClient.possessedStateFlags & ControllerMovePayload.FLAG_SHIFT_KEY_DOWN) != 0;
        this.updatePlayerPose();
        this.updateSwingTime();
        this.updateBob();
        this.calculateEntityAnimation(false);
        EntityControlClient.updatePortalEffect(
                Minecraft.getInstance(),
                (LocalPlayer) (Object) this,
                (EntityControlClient.possessedStateFlags & ControllerMovePayload.FLAG_IN_PORTAL) != 0
        );
        ci.cancel();
    }

    @WrapWithCondition(
            method = "swing",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V")
    )
    private boolean entityControl$suppressControllerBodySwingPacket(ClientPacketListener connection, Packet<?> packet) {
        return !EntityControlClient.isControlling();
    }

    @Inject(method = "sendPosition", at = @At("HEAD"), cancellable = true)
    private void entityControl$suppressPossessedMovePackets(CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked()) {
            ci.cancel();
        }
    }
}
