package me.mizab.mixin;

import java.util.Map;
import me.mizab.EntityControl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "handleEquipmentChanges", at = @At("HEAD"), cancellable = true)
	private void entityControl$suppressControllerEquipmentChanges(Map<EquipmentSlot, ItemStack> map, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player && EntityControl.isControlling(player.getUUID())) {
			ci.cancel();
		}
	}
}
