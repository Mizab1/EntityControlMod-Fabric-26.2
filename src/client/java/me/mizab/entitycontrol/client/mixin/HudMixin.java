package me.mizab.entitycontrol.client.mixin;

import me.mizab.entitycontrol.client.EntityControlClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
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

    @Redirect(
            method = "extractFood",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getFoodData()Lnet/minecraft/world/food/FoodData;")
    )
    private FoodData entityControl$redirectFoodData(Player player) {
        if (EntityControlClient.isControlling()) {
            player.getFoodData().setFoodLevel(EntityControlClient.victimFoodLevel);
            player.getFoodData().setSaturation(EntityControlClient.victimSaturation);
        }
        return player.getFoodData();
    }

    @Redirect(
            method = "extractHotbarAndDecorations",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;canHurtPlayer()Z")
    )
    private boolean entityControl$showHealthInControl(MultiPlayerGameMode gameMode) {
        if (EntityControlClient.isControlling()) {
            return true;
        }
        return gameMode.canHurtPlayer();
    }
}
