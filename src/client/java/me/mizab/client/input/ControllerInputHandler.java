package me.mizab.client.input;

import me.mizab.network.payload.InputPayload;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

public final class ControllerInputHandler {
    public static KeyMapping EXIT;

    private ControllerInputHandler() {
    }

    public static void init() {
        EXIT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.controlmod.exit", 88, Category.MISC));
    }

    public static void handleInput(Minecraft client, int targetId) {
        Options options = client.options;
        Entity cameraEntity = client.getCameraEntity();
        boolean hasOpenScreen = client.gui.screen() != null;
        float forwardImpulse = 0.0F;
        float strafeImpulse = 0.0F;
        int flags = 0;

        if (!hasOpenScreen) {
            if (options.keyUp.isDown()) {
                forwardImpulse++;
            }
            if (options.keyDown.isDown()) {
                forwardImpulse--;
            }
            if (options.keyLeft.isDown()) {
                strafeImpulse++;
            }
            if (options.keyRight.isDown()) {
                strafeImpulse--;
            }
            if (options.keyJump.isDown()) {
                flags |= 1;
            }
            if (options.keyShift.isDown()) {
                flags |= 2;
            }
            if (options.keySprint.isDown()) {
                flags |= 4;
            }
            if (options.keyAttack.isDown()) {
                flags |= 8;
            }
            if (options.keyUse.isDown()) {
                flags |= 16;
            }
        }

        boolean controllingPlayer = (targetId >= 0 && cameraEntity instanceof Player && cameraEntity != client.player);
        if (controllingPlayer) {
            if (options.keyInventory.consumeClick()) {
                client.gui.setScreen(new InventoryScreen(client.player));
            }
        } else {
            while (options.keyInventory.consumeClick()) {
                flags |= 32;
            }
        }

        while (EXIT.consumeClick()) {
            flags |= 64;
        }

        while (options.keyAttack.consumeClick()) {
        }
        while (options.keyUse.consumeClick()) {
        }

        options.keyAttack.setDown(false);
        options.keyUse.setDown(false);

        ClientPlayNetworking.send(new InputPayload(forwardImpulse, strafeImpulse, client.player.getYRot(), client.player.getXRot(), flags));
    }
}
