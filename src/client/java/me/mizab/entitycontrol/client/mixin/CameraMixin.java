package me.mizab.entitycontrol.client.mixin;

import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Inject(method = "alignWithEntity", at = @At("HEAD"))
    private void entityControl$onAlignWithEntity(float partialTick, CallbackInfo ci) {
        if (EntityControlClient.isVictimInputLocked() && EntityControlClient.hasVictimLook) {
            EntityControlClient.updateSmoothLook();
        }
    }

    @Redirect(
            method = "alignWithEntity",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F")
    )
    private float entityControl$redirectViewYRot(Entity entity, float a) {
        if (EntityControlClient.isControlling()) {
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) {
                return client.player.getViewYRot(a);
            }
        }
        return entity.getViewYRot(a);
    }

    @Redirect(
            method = "alignWithEntity",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F")
    )
    private float entityControl$redirectViewXRot(Entity entity, float a) {
        if (EntityControlClient.isControlling()) {
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) {
                return client.player.getViewXRot(a);
            }
        }
        return entity.getViewXRot(a);
    }
}
