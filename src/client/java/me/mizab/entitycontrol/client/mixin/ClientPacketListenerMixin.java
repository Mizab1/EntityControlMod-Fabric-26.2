package me.mizab.entitycontrol.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Prevents the server's echoed swing animation packet from re-swinging the possessed player after an instant local click swing,
 * while mirroring non-echo mining swings to the controller's first-person hand.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @WrapWithCondition(
            method = "handleAnimate",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;swing(Lnet/minecraft/world/InteractionHand;)V")
    )
    private boolean entityControl$handleControllerTargetAnimate(LivingEntity instance, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && instance instanceof RemotePlayer) {
            if (EntityControlClient.shouldConsumeServerSwingEcho(instance)) {
                return false;
            }
            Minecraft client = Minecraft.getInstance();
            if (EntityControlClient.isControlling() && client.player != null && client.getCameraEntity() == instance) {
                client.player.swing(InteractionHand.MAIN_HAND);
            }
        }
        return true;
    }
}
