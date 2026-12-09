package me.mizab.entitycontrol.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.authlib.GameProfile;
import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Simulates local player physics directly on the possessed RemotePlayer on the controller client
 * so movement, jumping, swimming, crouching, and collision feel 0 ms responsive.
 */
@Mixin(RemotePlayer.class)
public abstract class RemotePlayerMixin extends AbstractClientPlayer {
    @Shadow
    private Vec3 lerpDeltaMovement;
    @Shadow
    private int lerpDeltaMovementSteps;
    @Unique
    private boolean entityControl$wasControlled = false;
    @Unique
    private boolean entityControl$crouching = false;
    @Unique
    private int entityControl$sprintTriggerTime = 0;
    @Unique
    private boolean entityControl$wasJumpDown = false;
    @Unique
    private boolean entityControl$wasForward = false;

    protected RemotePlayerMixin(ClientLevel level, GameProfile profile) {
        super(level, profile);
    }

    @Unique
    private boolean entityControl$isLocalControllerTarget() {
        return EntityControlClient.isControlling() && Minecraft.getInstance().getCameraEntity() == (Object) this;
    }

    @Unique
    private void entityControl$resetControlState() {
        this.noPhysics = true;
        this.entityControl$wasControlled = false;
        this.entityControl$crouching = false;
        this.entityControl$sprintTriggerTime = 0;
        this.entityControl$wasJumpDown = false;
        this.entityControl$wasForward = false;
    }

    @Override
    protected boolean isLocalClientAuthoritative() {
        return this.entityControl$isLocalControllerTarget() || super.isLocalClientAuthoritative();
    }

    @Override
    public boolean canSimulateMovement() {
        return this.entityControl$isLocalControllerTarget() || super.canSimulateMovement();
    }

    @Override
    public boolean isEffectiveAi() {
        return this.entityControl$isLocalControllerTarget() || super.isEffectiveAi();
    }

    @Override
    public boolean isCrouching() {
        if (this.entityControl$isLocalControllerTarget()) {
            return this.entityControl$crouching;
        }
        return super.isCrouching();
    }

    @Override
    protected void applyInput() {
        if (!this.entityControl$isLocalControllerTarget()) {
            super.applyInput();
            return;
        }
        Minecraft client = Minecraft.getInstance();
        boolean hasScreen = client.gui.screen() != null;
        Options options = client.options;
        float forward = hasScreen ? 0.0F : EntityControlClient.collectForwardImpulse(options);
        float strafe = hasScreen ? 0.0F : EntityControlClient.collectStrafeImpulse(options);
        boolean jump = !hasScreen && options.keyJump.isDown();

        Vec2 scaled = this.entityControl$modifyInput(new Vec2(strafe, forward));
        this.xxa = scaled.x;
        this.zza = scaled.y;
        this.jumping = jump;
    }

    @Unique
    private boolean entityControl$isMovingSlowly() {
        return this.entityControl$crouching || this.isVisuallyCrawling();
    }

    @Unique
    private Vec2 entityControl$modifyInput(Vec2 move) {
        if (move.lengthSquared() == 0.0F) {
            return move;
        }
        Vec2 scaled = move.scale(0.98F);
        if (this.isUsingItem() && !this.isPassenger()) {
            UseEffects effects = this.getUseItem().getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
            scaled = scaled.scale(effects.speedMultiplier());
        }
        if (this.entityControl$isMovingSlowly()) {
            float sneakingSpeed = (float) this.getAttributeValue(Attributes.SNEAKING_SPEED);
            scaled = scaled.scale(sneakingSpeed);
        }
        return entityControl$modifyInputSpeedForSquareMovement(scaled);
    }

    @Unique
    private static Vec2 entityControl$modifyInputSpeedForSquareMovement(Vec2 input) {
        float length = input.length();
        if (length <= 0.0F) {
            return input;
        }
        Vec2 normalized = input.scale(1.0F / length);
        float ax = Math.abs(normalized.x);
        float ay = Math.abs(normalized.y);
        float ratio = ay > ax ? ax / ay : ay / ax;
        float distToEdge = Mth.sqrt(1.0F + Mth.square(ratio));
        float finalScale = Math.min(length * distToEdge, 1.0F);
        return normalized.scale(finalScale);
    }

    @Unique
    private boolean entityControl$isSlowDueToUsingItem() {
        if (!this.isUsingItem()) {
            return false;
        }
        UseEffects effects = this.getUseItem().getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
        return !effects.canSprint();
    }

    @Unique
    private boolean entityControl$isSprintingPossible(boolean allowShallowWater) {
        return !this.isMobilityRestricted()
                && this.hasEnoughFoodToDoExhaustiveManoeuvres()
                && (allowShallowWater || !this.isInShallowWater());
    }

    @Unique
    private boolean entityControl$canStartSprinting(boolean hasForward) {
        return !this.isSprinting()
                && hasForward
                && this.entityControl$isSprintingPossible(this.getAbilities().flying)
                && !this.entityControl$isSlowDueToUsingItem()
                && (!this.isFallFlying() || this.isUnderWater())
                && (!this.entityControl$isMovingSlowly() || this.isUnderWater());
    }

    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void entityControl$simulateControlledPhysics(CallbackInfo ci) {
        if (!this.entityControl$isLocalControllerTarget()) {
            if (this.entityControl$wasControlled) {
                this.entityControl$resetControlState();
            }
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }

        if (!this.entityControl$wasControlled) {
            // Drop any cached pre-possession velocity/lerp before local physics begins.
            this.setDeltaMovement(Vec3.ZERO);
            this.lerpDeltaMovement = Vec3.ZERO;
            this.lerpDeltaMovementSteps = 0;
            this.xxa = 0.0F;
            this.zza = 0.0F;
            this.yya = 0.0F;
            this.jumping = false;
            this.jumpTriggerTime = 0;
            EntityControlClient.syncControllerLookFromTarget(this);
        }

        this.entityControl$wasControlled = true;
        this.noPhysics = this.isSpectator();
        if (this.getInterpolation().hasActiveInterpolation()) {
            this.getInterpolation().cancel();
        }

        float controllerYaw = client.player.getYRot();
        float controllerPitch = client.player.getXRot();
        this.setYRot(controllerYaw);
        this.setXRot(controllerPitch);
        this.setYHeadRot(controllerYaw);
        this.setYBodyRot(controllerYaw);

        if (this.entityControl$sprintTriggerTime > 0) {
            this.entityControl$sprintTriggerTime--;
        }

        boolean hasScreen = client.gui.screen() != null;
        Options options = client.options;
        float forward = hasScreen ? 0.0F : EntityControlClient.collectForwardImpulse(options);
        boolean forwardPressed = forward > 0.0F;
        boolean backwardPressed = forward < 0.0F;
        boolean jumpDown = !hasScreen && options.keyJump.isDown();
        boolean shiftDown = !hasScreen && options.keyShift.isDown();
        boolean sprintKeyDown = !hasScreen && options.keySprint.isDown();
        boolean prevJumpDown = this.entityControl$wasJumpDown;
        boolean prevForward = this.entityControl$wasForward;

        this.setShiftKeyDown(shiftDown);
        Abilities abilities = this.getAbilities();
        this.entityControl$crouching = !abilities.flying
                && !this.isSwimming()
                && !this.isPassenger()
                && this.canPlayerFitWithinBlocksAndEntitiesWhen(Pose.CROUCHING)
                && (this.isShiftKeyDown() || (!this.isSleeping() && !this.canPlayerFitWithinBlocksAndEntitiesWhen(Pose.STANDING)));
        this.updatePlayerPose();

        if (shiftDown || (this.entityControl$isSlowDueToUsingItem() && !this.isPassenger()) || backwardPressed) {
            this.entityControl$sprintTriggerTime = 0;
        }

        if (this.entityControl$canStartSprinting(forwardPressed)) {
            if (!prevForward) {
                if (this.entityControl$sprintTriggerTime > 0) {
                    this.setSprinting(true);
                } else {
                    this.entityControl$sprintTriggerTime = options.sprintWindow().get();
                }
            }
            if (sprintKeyDown) {
                this.setSprinting(true);
            }
        }

        if (this.isSprinting()) {
            if (this.isSwimming()) {
                boolean stopSwimSprint = !this.entityControl$isSprintingPossible(true)
                        || !this.isInWater()
                        || (!forwardPressed && !this.onGround() && !shiftDown);
                if (stopSwimSprint) {
                    this.setSprinting(false);
                }
            } else {
                boolean stopRunSprint = !this.entityControl$isSprintingPossible(abilities.flying)
                        || !forwardPressed
                        || (this.horizontalCollision && !this.minorHorizontalCollision);
                if (stopRunSprint) {
                    this.setSprinting(false);
                }
            }
        }

        boolean toggledFly = false;
        if (abilities.mayfly) {
            if (this.isSpectator()) {
                if (!abilities.flying) {
                    abilities.flying = true;
                    toggledFly = true;
                }
            } else if (!prevJumpDown && jumpDown) {
                if (this.jumpTriggerTime == 0) {
                    this.jumpTriggerTime = 7;
                } else if (!this.isSwimming() && !this.isPassenger()) {
                    abilities.flying = !abilities.flying;
                    if (abilities.flying && this.onGround()) {
                        this.jumpFromGround();
                    }
                    toggledFly = true;
                    this.jumpTriggerTime = 0;
                }
            }
        }

        if (jumpDown && !toggledFly && !prevJumpDown && !this.onClimbable()) {
            this.tryToStartFallFlying();
        }

        if (this.isInWater() && shiftDown && this.isAffectedByFluids()) {
            this.goDownInWater();
        }

        if (abilities.flying) {
            int vertical = 0;
            if (shiftDown) {
                vertical--;
            }
            if (jumpDown) {
                vertical++;
            }
            if (vertical != 0) {
                this.setDeltaMovement(this.getDeltaMovement().add(0.0, vertical * abilities.getFlyingSpeed() * 3.0F, 0.0));
            }
        }

        super.aiStep();

        if (this.onGround() && abilities.flying && !this.isSpectator()) {
            abilities.flying = false;
        }

        this.entityControl$wasJumpDown = jumpDown;
        this.entityControl$wasForward = forwardPressed;
        ci.cancel();
    }

    @WrapWithCondition(
            method = "tick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/RemotePlayer;calculateEntityAnimation(Z)V")
    )
    private boolean entityControl$skipDuplicateRemoteAnimation(RemotePlayer instance, boolean includeHeight) {
        return !this.entityControl$isLocalControllerTarget();
    }

    @Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
    private void entityControl$enableControlledPoseUpdate(CallbackInfo ci) {
        if (this.entityControl$isLocalControllerTarget()) {
            super.updatePlayerPose();
            ci.cancel();
        }
    }

    @Inject(method = "lerpMotion", at = @At("HEAD"), cancellable = true)
    private void entityControl$ignoreServerMotionEcho(Vec3 movement, CallbackInfo ci) {
        if (this.entityControl$isLocalControllerTarget()) {
            // Server knockback/teleports arrive via ControllerResyncPayload; ignore echoed velocity packets.
            ci.cancel();
        }
    }
}
