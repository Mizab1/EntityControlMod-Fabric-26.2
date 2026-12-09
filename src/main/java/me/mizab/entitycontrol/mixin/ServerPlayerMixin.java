package me.mizab.entitycontrol.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.datafixers.util.Either;
import java.util.OptionalInt;
import me.mizab.entitycontrol.EntityControl;
import me.mizab.entitycontrol.Session;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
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

    @ModifyExpressionValue(
        method = "tick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;wantsToStopRiding()Z")
    )
    private boolean entityControl$preventShiftExitCamera(boolean original) {
        return !EntityControl.isControlling(this) && original;
    }

    @Inject(method = "openMenu", at = @At("HEAD"), cancellable = true)
    private void entityControl$redirectMenuToController(MenuProvider menu, CallbackInfoReturnable<OptionalInt> cir) {
        ServerPlayer controller = EntityControl.menuRedirectController;
        if (controller != null && (Object) this != controller) {
            EntityControl.menuRedirectController = null;
            try {
                cir.setReturnValue(controller.openMenu(menu));
            } finally {
                EntityControl.menuRedirectController = controller;
            }
        }
    }

    @Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z", at = @At("HEAD"), cancellable = true)
    private void entityControl$blockPossessedRiding(Entity entity, boolean force, boolean sendEventAndTriggers, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (EntityControl.isTarget(player.getUUID())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "startSleepInBed", at = @At("HEAD"), cancellable = true)
    private void entityControl$blockPossessedSleeping(BlockPos pos, CallbackInfoReturnable<Either<Player.BedSleepingProblem, Unit>> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (EntityControl.isTarget(player.getUUID())) {
            cir.setReturnValue(Either.left(Player.BedSleepingProblem.OTHER_PROBLEM));
        }
    }
}
