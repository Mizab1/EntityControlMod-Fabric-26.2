package me.mizab.client;

import me.mizab.client.camera.SmoothCameraHandler;
import me.mizab.client.input.ControllerInputHandler;
import me.mizab.client.overlay.PossessedVignetteOverlay;
import me.mizab.network.payload.HungerPayload;
import me.mizab.network.payload.PossessedLookPayload;
import me.mizab.network.payload.PossessedPayload;
import me.mizab.network.payload.StatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public class EntityControlClient implements ClientModInitializer {
    public static volatile int victimFoodLevel = 20;
    public static volatile float victimSaturation = 5.0f;
    static volatile int targetId = -1;
    static volatile boolean rotatable;
    static volatile boolean initRot;

    public static boolean isControlling() {
        return targetId >= 0 && rotatable;
    }

    // Delegates for backwards compatibility
    public static boolean isVictimPossessed() {
        return SmoothCameraHandler.isVictimPossessed;
    }

    public static void updateSmoothLook() {
        SmoothCameraHandler.updateSmoothLook();
    }

    @Override
    public void onInitializeClient() {
        ControllerInputHandler.init();
        PossessedVignetteOverlay.register();

        ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> {
            targetId = payload.targetId();
            rotatable = payload.rotatable();
            initRot = targetId >= 0;
            if (targetId < 0) {
                victimFoodLevel = 20;
                victimSaturation = 5.0f;
                Minecraft client = Minecraft.getInstance();
                if (client.player != null) {
                    client.player.xBob = client.player.getXRot();
                    client.player.xBobO = client.player.getXRot();
                    client.player.yBob = client.player.getYRot();
                    client.player.yBobO = client.player.getYRot();
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(HungerPayload.TYPE, (payload, context) -> {
            victimFoodLevel = payload.foodLevel();
            victimSaturation = payload.saturation();
            Minecraft client = Minecraft.getInstance();
            if (client.level != null && client.getCameraEntity() instanceof Player player) {
                player.getFoodData().setFoodLevel(payload.foodLevel());
                player.getFoodData().setSaturation(payload.saturation());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(PossessedPayload.TYPE, (payload, context) -> {
            SmoothCameraHandler.onPossessed(payload.possessed());
        });

        ClientPlayNetworking.registerGlobalReceiver(PossessedLookPayload.TYPE, (payload, context) -> {
            SmoothCameraHandler.onPossessedLook(payload.yaw(), payload.pitch());
        });

        ClientTickEvents.START_CLIENT_TICK.register(EntityControlClient::startTick);
        ClientTickEvents.END_CLIENT_TICK.register(EntityControlClient::endTick);
    }

    static void startTick(Minecraft client) {
        if (client.player == null || client.level == null) {
            targetId = -1;
            SmoothCameraHandler.reset();
        } else if (SmoothCameraHandler.isVictimPossessed && SmoothCameraHandler.hasVictimLook) {
            SmoothCameraHandler.updateSmoothLook();

            if (client.options.getCameraType() != CameraType.FIRST_PERSON) {
                client.options.setCameraType(CameraType.FIRST_PERSON);
            }
        } else if (targetId >= 0) {
            Entity cameraEntity = client.getCameraEntity();
            if (initRot && cameraEntity != null && cameraEntity != client.player) {
                float yaw = cameraEntity.getYRot();
                float pitch = cameraEntity.getXRot();
                client.player.setYRot(yaw);
                client.player.setXRot(pitch);
                client.player.yRotO = yaw;
                client.player.xRotO = pitch;
                client.player.xBob = pitch;
                client.player.xBobO = pitch;
                client.player.yBob = yaw;
                client.player.yBobO = yaw;
                initRot = false;
            }

            ControllerInputHandler.handleInput(client, targetId);
        }
    }

    static void endTick(Minecraft client) {
        if (SmoothCameraHandler.isVictimPossessed && SmoothCameraHandler.hasVictimLook && client.player != null) {
            SmoothCameraHandler.applyTickSmoothing(client.player);
        } else if (targetId >= 0 && rotatable && client.player != null) {
            client.player.yBobO = client.player.yBob;
            client.player.xBobO = client.player.xBob;
            client.player.xBob += (client.player.getXRot() - client.player.xBob) * 0.5F;
            client.player.yBob += (client.player.getYRot() - client.player.yBob) * 0.5F;

            Entity cameraEntity = client.getCameraEntity();
            if (cameraEntity != null && cameraEntity != client.player) {
                float yaw = client.player.getYRot();
                float pitch = Mth.clamp(client.player.getXRot(), -90.0F, 90.0F);
                cameraEntity.yRotO = cameraEntity.getYRot();
                cameraEntity.xRotO = cameraEntity.getXRot();
                cameraEntity.setYRot(yaw);
                cameraEntity.setXRot(pitch);
                if (cameraEntity instanceof LivingEntity livingCameraEntity) {
                    livingCameraEntity.setYHeadRot(yaw);
                    livingCameraEntity.setYBodyRot(yaw);
                }
            }
        }
    }
}
