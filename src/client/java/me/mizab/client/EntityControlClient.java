package me.mizab.client;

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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public class EntityControlClient implements ClientModInitializer {
	static volatile int targetId = -1;
	static volatile boolean rotatable;
	static volatile boolean initRot;
	static KeyMapping EXIT;

	@Override
	public void onInitializeClient() {
		EXIT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.controlmod.exit", 88, Category.MISC));
		ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (p, ctx) -> {
			targetId = p.targetId();
			rotatable = p.rotatable();
			initRot = targetId >= 0;
		});
		ClientTickEvents.START_CLIENT_TICK.register(EntityControlClient::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(EntityControlClient::endTick);
	}

	static void startTick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			targetId = -1;
		} else if (targetId >= 0) {
			Options o = mc.options;
			Entity cam = mc.getCameraEntity();
			if (initRot && cam != null && cam != mc.player) {
				mc.player.setYRot(cam.getYRot());
				mc.player.setXRot(cam.getXRot());
				initRot = false;
			}

			boolean gui = mc.gui.screen() != null;
			float f = 0.0F;
			float s = 0.0F;
			int flags = 0;
			if (!gui) {
				if (o.keyUp.isDown()) {
					f++;
				}

				if (o.keyDown.isDown()) {
					f--;
				}

				if (o.keyLeft.isDown()) {
					s++;
				}

				if (o.keyRight.isDown()) {
					s--;
				}

				if (o.keyJump.isDown()) {
					flags |= 1;
				}

				if (o.keyShift.isDown()) {
					flags |= 2;
				}

				if (o.keySprint.isDown()) {
					flags |= 4;
				}

				if (o.keyAttack.isDown()) {
					flags |= 8;
				}

				if (o.keyUse.isDown()) {
					flags |= 16;
				}
			}

			while (o.keyInventory.consumeClick()) {
				flags |= 32;
			}

			while (EXIT.consumeClick()) {
				flags |= 64;
			}

			while (o.keyAttack.consumeClick()) {
			}

			while (o.keyUse.consumeClick()) {
			}

			o.keyAttack.setDown(false);
			o.keyUse.setDown(false);
			ClientPlayNetworking.send(new InputPayload(f, s, mc.player.getYRot(), mc.player.getXRot(), flags));
		}
	}

	static void endTick(Minecraft mc) {
		if (targetId >= 0 && rotatable && mc.player != null) {
			Entity cam = mc.getCameraEntity();
			if (cam != null && cam != mc.player) {
				float y = mc.player.getYRot();
				float p = Mth.clamp(mc.player.getXRot(), -90.0F, 90.0F);
				cam.yRotO = cam.getYRot();
				cam.xRotO = cam.getXRot();
				cam.setYRot(y);
				cam.setXRot(p);
				if (cam instanceof LivingEntity le) {
					le.setYHeadRot(y);
					le.setYBodyRot(y);
				}
			}
		}
	}
}