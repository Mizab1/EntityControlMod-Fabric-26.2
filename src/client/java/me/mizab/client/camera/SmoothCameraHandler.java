package me.mizab.client.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;

public final class SmoothCameraHandler {
    public static volatile boolean isVictimPossessed = false;
    public static volatile float victimTargetYaw;
    public static volatile float victimTargetPitch;
    public static volatile boolean hasVictimLook = false;
    public static float currentSmoothedYaw;
    public static float currentSmoothedPitch;
    private static long lastSmoothTime = 0L;

    private SmoothCameraHandler() {
    }

    public static void onPossessed(boolean possessed) {
        isVictimPossessed = possessed;
        if (!possessed) {
            reset();
        }
    }

    public static void onPossessedLook(float yaw, float pitch) {
        victimTargetYaw = yaw;
        victimTargetPitch = pitch;
        if (!hasVictimLook) {
            currentSmoothedYaw = yaw;
            currentSmoothedPitch = pitch;
            lastSmoothTime = Util.getMillis();
            hasVictimLook = true;

            Minecraft client = Minecraft.getInstance();
            if (client.player != null) {
                applyRotation(client.player, currentSmoothedYaw, currentSmoothedPitch);
            }
        }
    }

    public static void reset() {
        hasVictimLook = false;
        lastSmoothTime = 0L;
    }

    public static void updateSmoothLook() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }

        long now = Util.getMillis();
        if (lastSmoothTime == 0L) {
            lastSmoothTime = now;
            currentSmoothedYaw = client.player.getYRot();
            currentSmoothedPitch = client.player.getXRot();
        }

        float dt = (float) (now - lastSmoothTime) / 1000.0F;
        lastSmoothTime = now;
        if (dt > 0.1F) {
            dt = 0.1F;
        }

        float deltaYaw = Mth.wrapDegrees(victimTargetYaw - currentSmoothedYaw);
        float deltaPitch = victimTargetPitch - currentSmoothedPitch;

        if (Math.abs(deltaYaw) < 0.001F && Math.abs(deltaPitch) < 0.001F) {
            currentSmoothedYaw = victimTargetYaw;
            currentSmoothedPitch = victimTargetPitch;
        } else if (dt > 0.0F) {
            // Speed 28.0 gives instantaneous response with silky smooth interpolation across any frame rate (60/144/240Hz)
            float factor = 1.0F - (float) Math.exp(-28.0F * dt);
            currentSmoothedYaw += deltaYaw * factor;
            currentSmoothedPitch += deltaPitch * factor;
        }

        applyRotation(client.player, currentSmoothedYaw, currentSmoothedPitch);
    }

    public static void applyTickSmoothing(Player player) {
        if (player != null) {
            player.yRotO = currentSmoothedYaw;
            player.xRotO = currentSmoothedPitch;
            player.setYRot(currentSmoothedYaw);
            player.setXRot(currentSmoothedPitch);
            player.setYHeadRot(currentSmoothedYaw);
            player.setYBodyRot(currentSmoothedYaw);
        }
    }

    private static void applyRotation(Player player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        player.setYBodyRot(yaw);
        player.yBodyRotO = yaw;
    }
}
