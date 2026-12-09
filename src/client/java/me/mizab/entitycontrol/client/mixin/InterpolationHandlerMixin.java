package me.mizab.entitycontrol.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cuts multi-tick client interpolation lag on the entity the controller's camera is attached to.
 */
@Mixin(InterpolationHandler.class)
public abstract class InterpolationHandlerMixin {
    @Shadow @Final private Entity entity;

    @ModifyExpressionValue(
            method = "interpolateTo(Lnet/minecraft/world/phys/Vec3;FF)V",
            at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/InterpolationHandler;interpolationSteps:I")
    )
    private int entityControl$reduceControlledInterpolation(int original) {
        if (EntityControlClient.isControlling() && Minecraft.getInstance().getCameraEntity() == this.entity) {
            return Math.min(original, 1);
        }
        return original;
    }
}
