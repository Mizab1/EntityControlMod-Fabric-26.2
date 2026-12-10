package me.mizab.entitycontrol.mixin;

import java.util.Map;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "handleEquipmentChanges", at = @At("HEAD"), cancellable = true)
	private void entityControl$suppressControllerEquipmentChanges(Map<EquipmentSlot, ItemStack> map, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player && EntityControl.isControlling(player.getUUID())) {
			ci.cancel();
		}
	}

	@Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
	private void entityControl$notPushable(CallbackInfoReturnable<Boolean> cir) {
		if (EntityControl.isControlling(this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "attackable", at = @At("HEAD"), cancellable = true)
	private void entityControl$notAttackable(CallbackInfoReturnable<Boolean> cir) {
		if (EntityControl.isControlling(this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true)
	private void entityControl$skipPushEntities(CallbackInfo ci) {
		if (EntityControl.isControlling(this)) {
			ci.cancel();
		}
	}

	@Inject(method = "doPush", at = @At("HEAD"), cancellable = true)
	private void entityControl$skipDoPush(Entity other, CallbackInfo ci) {
		if (EntityControl.isControlling(this) || EntityControl.isControlling(other)) {
			ci.cancel();
		}
	}

	@Inject(
			method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V",
			at = @At("RETURN")
	)
	private void entityControl$forwardPossessedKnockback(double strength, double x, double z, DamageSource source, float blockedRatio, boolean wasBlocked, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer victimPlayer
				&& !victimPlayer.level().isClientSide()
				&& EntityControl.isTarget(victimPlayer.getUUID())) {
			EntityControl.onVictimMotion(victimPlayer);
		}
	}
}
