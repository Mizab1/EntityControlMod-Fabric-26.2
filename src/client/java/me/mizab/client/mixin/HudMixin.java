package me.mizab.client.mixin;

import me.mizab.client.EntityControlClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Hud.class)
public abstract class HudMixin {
    @Shadow
    private Player getCameraPlayer() {
        throw new AssertionError();
    }

    @Redirect(
            method = "extractItemHotbar",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;getCameraPlayer()Lnet/minecraft/world/entity/player/Player;")
    )
    private Player entityControl$redirectHotbarPlayer(Hud hud) {
        if (EntityControlClient.isControlling()) {
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) {
                return client.player;
            }
        }
        return this.getCameraPlayer();
    }
}
