package me.mizab.client;

import me.mizab.HungerPayload;
import me.mizab.InputPayload;
import me.mizab.StatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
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
	static KeyMapping EXIT;

	public static boolean isControlling() {
		return targetId >= 0 && rotatable;
	}

	@Override
	public void onInitializeClient() {
		EXIT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.controlmod.exit", 88, Category.MISC));
		ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> {
			targetId = payload.targetId();
			rotatable = payload.rotatable();
			initRot = targetId >= 0;
			if (targetId < 0) {
				victimFoodLevel = 20;
				victimSaturation = 5.0f;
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
		ClientTickEvents.START_CLIENT_TICK.register(EntityControlClient::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(EntityControlClient::endTick);
	}

	static void startTick(Minecraft client) {
		if (client.player == null || client.level == null) {
			targetId = -1;
		} else if (targetId >= 0) {
			Options options = client.options;
			Entity cameraEntity = client.getCameraEntity();
			if (initRot && cameraEntity != null && cameraEntity != client.player) {
				client.player.setYRot(cameraEntity.getYRot());
				client.player.setXRot(cameraEntity.getXRot());
				initRot = false;
			}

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

	static void endTick(Minecraft client) {
		if (targetId >= 0 && rotatable && client.player != null) {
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
