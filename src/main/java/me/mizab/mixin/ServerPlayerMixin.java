package me.mizab.mixin;

import me.mizab.EntityControl;
import me.mizab.session.Session;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(
        method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
        at = @At("HEAD"),
        cancellable = true
    )
    private void entityControl$dropFromVictim(ItemStack itemStack, boolean randomly, boolean thrownFromHand, CallbackInfoReturnable<ItemEntity> cir) {
        if (itemStack.isEmpty()) {
            return;
        }

        ServerPlayer controller = (ServerPlayer) (Object) this;
        Session session = EntityControl.getSession(controller.getUUID());
        if (session != null) {
            Entity target = EntityControl.find(controller.level().getServer(), session.target);
            if (target instanceof LivingEntity targetLiving && targetLiving.isAlive()) {
                ItemEntity dropped = targetLiving.drop(itemStack, randomly, thrownFromHand);
                if (targetLiving instanceof ServerPlayer victimPlayer) {
                    EntityControl.copyInventory(controller.getInventory(), victimPlayer.getInventory());
                    victimPlayer.inventoryMenu.broadcastChanges();
                    session.lastControllerChangeCount = controller.getInventory().getTimesChanged();
                    session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
                }
                controller.inventoryMenu.broadcastChanges();
                cir.setReturnValue(dropped);
            }
        }
    }
}
