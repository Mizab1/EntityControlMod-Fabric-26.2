package me.mizab.entitycontrol.mixin;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void entityControl$blockControllerPickup(Player player, CallbackInfo ci) {
        if (EntityControl.isControlling(player)) {
            ci.cancel();
        }
    }

    @Inject(method = "playerTouch", at = @At("RETURN"))
    private void entityControl$afterPlayerTouch(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer serverPlayer && EntityControl.isTarget(serverPlayer.getUUID())) {
            EntityControl.syncVictimPickup(serverPlayer);
        }
    }
}
