package me.mizab.entitycontrol.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerEntity.class)
public abstract class ServerEntityMixin {
	@Shadow @Final private Entity entity;

	@Redirect(
			method = "sendPairingData",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;")
	)
	private ItemStack entityControl$hideControllerPairingEquipment(LivingEntity livingEntity, EquipmentSlot slot) {
		if (this.entity instanceof ServerPlayer player && EntityControl.isControlling(player.getUUID())) {
			return ItemStack.EMPTY;
		}
		return livingEntity.getItemBySlot(slot);
	}

	@ModifyExpressionValue(
			method = "sendChanges",
			at = @At(value = "FIELD", target = "Lnet/minecraft/server/level/ServerEntity;updateInterval:I")
	)
	private int entityControl$syncControlledTargetEveryTick(int original) {
		return EntityControl.isTargetEntity(this.entity) ? 1 : original;
	}

	@Inject(
			method = "sendChanges",
			at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/Entity;hurtMarked:Z", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER)
	)
	private void entityControl$forwardVictimKnockback(CallbackInfo ci) {
		if (this.entity instanceof ServerPlayer victimPlayer && EntityControl.isTarget(victimPlayer.getUUID())) {
			EntityControl.onVictimHurtMotion(victimPlayer);
		}
	}
}
