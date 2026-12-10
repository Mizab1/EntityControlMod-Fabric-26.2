package me.mizab.entitycontrol.client;

import java.util.Set;
import java.util.UUID;

import com.mojang.blaze3d.platform.InputConstants;
import me.mizab.entitycontrol.EntityControl;
import me.mizab.entitycontrol.client.compat.FlashbackCompat;
import me.mizab.entitycontrol.network.payload.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.WinScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class EntityControlClient implements ClientModInitializer {
	public static volatile boolean isVictimPossessed = false;
	public static volatile float victimTargetYaw;
	public static volatile float victimTargetPitch;
	public static volatile boolean hasVictimLook = false;
	public static volatile float possessedFwd = 0.0F;
	public static volatile float possessedStrafe = 0.0F;
	public static volatile int possessedInputFlags = 0;
	public static volatile int possessedStateFlags = 0;
	private static volatile int clientResyncSeq = 0;
	public static float currentSmoothedYaw;
	public static float currentSmoothedPitch;
	private static long lastSmoothTime = 0L;
	private static final Identifier VIGNETTE_TEXTURE = Identifier.withDefaultNamespace("textures/misc/vignette.png");
	public static volatile int victimFoodLevel = 20;
	public static volatile float victimSaturation = 5.0f;
	private static volatile Set<UUID> controllingPlayers = Set.of();
	private static volatile Set<UUID> targetEntities = Set.of();
	static volatile int targetId = -1;
	static volatile boolean rotatable;
	static volatile boolean initRot;
	private static boolean wasKeyLocked = false;
	private static float lastSentCtrlFwd = Float.NaN;
	private static float lastSentCtrlStrafe = Float.NaN;
	private static int lastSentCtrlFlags = -1;
	private static int pendingLocalAttackSwings = 0;
	private static long localAttackSwingExpiryMs = 0L;
	private static ClientLevel lastControllerLevel = null;
	private static boolean waitPortalExitAfterDimChange = false;
	private static final boolean FLASHBACK_LOADED = FabricLoader.getInstance().isModLoaded("flashback");
	static KeyMapping EXIT;

	public static boolean isInFlashbackReplay() {
		return FLASHBACK_LOADED && FlashbackCompat.isInReplay();
	}

	public static boolean isVictimInputLocked() {
		return isVictimPossessed && !isInFlashbackReplay();
	}

	public static boolean isControlling() {
		return targetId >= 0 && rotatable && !isInFlashbackReplay();
	}

	@Override
	public void onInitializeClient() {
		EntityControl.clientControllingCheck = uuid -> controllingPlayers.contains(uuid);
		EntityControl.clientTargetCheck = uuid -> targetEntities.contains(uuid);
		EntityControl.clientPossessedCheck = () -> isVictimPossessed;
		EXIT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.entity_control.exit", 88, Category.MISC));
		ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> {
			if (isInFlashbackReplay()) {
				return;
			}
			int previousTargetId = targetId;
			targetId = payload.targetId();
			rotatable = payload.rotatable();
			initRot = targetId >= 0;
			if (targetId < 0 || targetId != previousTargetId) {
				clientResyncSeq = 0;
			}
			Minecraft client = Minecraft.getInstance();
			if (targetId >= 0) {
				if (client.level != null && client.level.getEntity(targetId) instanceof Entity target) {
					if (target instanceof RemotePlayer victim) {
						if (victim.getInterpolation().hasActiveInterpolation()) {
							victim.getInterpolation().cancel();
						}
						victim.setDeltaMovement(Vec3.ZERO);
					}
					syncControllerLookFromTarget(target);
				}
			} else {
				victimFoodLevel = 20;
				victimSaturation = 5.0f;
				lastSentCtrlFwd = Float.NaN;
				lastSentCtrlStrafe = Float.NaN;
				lastSentCtrlFlags = -1;
				pendingLocalAttackSwings = 0;
				localAttackSwingExpiryMs = 0L;
				lastControllerLevel = null;
				waitPortalExitAfterDimChange = false;
				if (client.getCameraEntity() instanceof RemotePlayer victim) {
					victim.noPhysics = true;
				}
				if (client.player != null) {
					client.player.portalEffectIntensity = 0.0F;
					client.player.oPortalEffectIntensity = 0.0F;
					client.player.xBob = client.player.getXRot();
					client.player.xBobO = client.player.getXRot();
					client.player.yBob = client.player.getYRot();
					client.player.yBobO = client.player.getYRot();
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(HungerPayload.TYPE, (payload, context) -> {
			if (isInFlashbackReplay()) {
				return;
			}
			victimFoodLevel = payload.foodLevel();
			victimSaturation = payload.saturation();
			Minecraft client = Minecraft.getInstance();
			if (client.level != null && client.getCameraEntity() instanceof Player player) {
				player.getFoodData().setFoodLevel(payload.foodLevel());
				player.getFoodData().setSaturation(payload.saturation());
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(PossessedPayload.TYPE, (payload, context) -> {
			if (isInFlashbackReplay()) {
				return;
			}
			isVictimPossessed = payload.possessed();
			if (!payload.possessed()) {
				hasVictimLook = false;
				lastSmoothTime = 0L;
				possessedFwd = 0.0F;
				possessedStrafe = 0.0F;
				possessedInputFlags = 0;
				possessedStateFlags = 0;
				Minecraft client = Minecraft.getInstance();
				if (client.player != null) {
					if (client.player.getInterpolation().hasActiveInterpolation()) {
						client.player.getInterpolation().cancel();
					}
					client.player.xBob = client.player.getXRot();
					client.player.xBobO = client.player.getXRot();
					client.player.yBob = client.player.getYRot();
					client.player.yBobO = client.player.getYRot();
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(ControllerResyncPayload.TYPE, (payload, context) -> {
			if (isInFlashbackReplay()) {
				return;
			}
			clientResyncSeq = payload.resyncSeq();
			Minecraft client = Minecraft.getInstance();
			if (client.level == null) {
				return;
			}
			Entity cameraEntity = client.getCameraEntity();
			if (!(cameraEntity instanceof RemotePlayer victim)) {
				return;
			}
			if (victim.getInterpolation().hasActiveInterpolation()) {
				victim.getInterpolation().cancel();
			}
			if (payload.teleport()) {
				victim.absSnapTo(payload.x(), payload.y(), payload.z(), victim.getYRot(), victim.getXRot());
				victim.setDeltaMovement(payload.vx(), payload.vy(), payload.vz());
				victim.setOldPosAndRot();
			} else {
				victim.setDeltaMovement(payload.vx(), payload.vy(), payload.vz());
				if (payload.vy() > 0.0) {
					victim.setOnGround(false);
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(PossessedPosPayload.TYPE, (payload, context) -> {
			if (isInFlashbackReplay()) {
				return;
			}
			possessedStateFlags = payload.stateFlags();
			Minecraft client = Minecraft.getInstance();
			if (!isVictimPossessed || client.player == null) {
				return;
			}
			LocalPlayer player = client.player;
			int flags = payload.stateFlags();
			boolean onGround = (flags & ControllerMovePayload.FLAG_ON_GROUND) != 0;
			boolean sprinting = (flags & ControllerMovePayload.FLAG_SPRINTING) != 0;
			boolean shiftDown = (flags & ControllerMovePayload.FLAG_SHIFT_KEY_DOWN) != 0;
			boolean swimming = (flags & ControllerMovePayload.FLAG_SWIMMING) != 0;
			boolean fallFlying = (flags & ControllerMovePayload.FLAG_FALL_FLYING) != 0;

			if (player.position().distanceToSqr(payload.x(), payload.y(), payload.z()) > 64.0) {
				if (player.getInterpolation().hasActiveInterpolation()) {
					player.getInterpolation().cancel();
				}
				player.setPos(payload.x(), payload.y(), payload.z());
				player.setOldPosAndRot();
			} else {
				player.getInterpolation().interpolateTo(
						new Vec3(payload.x(), payload.y(), payload.z()),
						player.getYRot(),
						player.getXRot()
				);
			}

			player.setDeltaMovement(payload.vx(), payload.vy(), payload.vz());
			player.setOnGround(onGround);
			player.setSprinting(sprinting);
			player.setShiftKeyDown(shiftDown);
			player.setSwimming(swimming);
			if (fallFlying && !player.isFallFlying()) {
				player.tryToStartFallFlying();
			} else if (!fallFlying && player.isFallFlying()) {
				player.stopFallFlying();
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(PossessedLookPayload.TYPE, (payload, context) -> {
			if (isInFlashbackReplay()) {
				return;
			}
			victimTargetYaw = payload.yaw();
			victimTargetPitch = payload.pitch();
			if (!hasVictimLook) {
				currentSmoothedYaw = payload.yaw();
				currentSmoothedPitch = payload.pitch();
				lastSmoothTime = Util.getMillis();
				hasVictimLook = true;

				Minecraft client = Minecraft.getInstance();
				if (client.player != null) {
					client.player.setYRot(currentSmoothedYaw);
					client.player.setXRot(currentSmoothedPitch);
					client.player.yRotO = currentSmoothedYaw;
					client.player.xRotO = currentSmoothedPitch;
					client.player.setYHeadRot(currentSmoothedYaw);
					client.player.yHeadRotO = currentSmoothedYaw;
					client.player.setYBodyRot(currentSmoothedYaw);
					client.player.yBodyRotO = currentSmoothedYaw;
					client.player.xBob = currentSmoothedPitch;
					client.player.xBobO = currentSmoothedPitch;
					client.player.yBob = currentSmoothedYaw;
					client.player.yBobO = currentSmoothedYaw;
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(ControllingPlayersPayload.TYPE, (payload, context) -> {
			controllingPlayers = Set.copyOf(payload.controllerUuids());
			targetEntities = Set.copyOf(payload.targetUuids());
		});
		ClientPlayNetworking.registerGlobalReceiver(PossessedInputPayload.TYPE, (payload, context) -> {
			if (isInFlashbackReplay()) {
				return;
			}
			possessedFwd = payload.fwd();
			possessedStrafe = payload.strafe();
			possessedInputFlags = payload.flags();
		});

		HudElementRegistry.attachElementBefore(
				VanillaHudElements.MISC_OVERLAYS,
				EntityControl.id("possessed_vignette"),
				(extractor, deltaTracker) -> {
					if (!isVictimInputLocked()) {
						return;
					}

					// Red vignette
					float time = (float) (Util.getMillis() % 2000L) / 2000.0F;
					float pulse = ((Mth.sin(time * (float) Math.PI * 2.0F) + 1.0F) / 2.0F) * 0.35F;
					int color = ARGB.colorFromFloat(1.0F, pulse, 1.0F, 1.0F);

					extractor.blit(
							RenderPipelines.VIGNETTE,
							VIGNETTE_TEXTURE,
							0, 0, 0.0F, 0.0F,
							extractor.guiWidth(), extractor.guiHeight(),
							extractor.guiWidth(), extractor.guiHeight(),
							color
					);
				}
		);
		ClientTickEvents.START_CLIENT_TICK.register(EntityControlClient::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(EntityControlClient::endTick);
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
		float factor = dt > 0.0F ? 1.0F - (float) Math.exp(-28.0F * dt) : 0.0F;

		if (Math.abs(deltaYaw) < 0.001F) {
			currentSmoothedYaw += deltaYaw;
		} else if (factor > 0.0F) {
			currentSmoothedYaw += deltaYaw * factor;
		}

		if (Math.abs(deltaPitch) < 0.001F) {
			currentSmoothedPitch = victimTargetPitch;
		} else if (factor > 0.0F) {
			currentSmoothedPitch += deltaPitch * factor;
		}

		client.player.setYRot(currentSmoothedYaw);
		client.player.setXRot(currentSmoothedPitch);
		client.player.yRotO = currentSmoothedYaw;
		client.player.xRotO = currentSmoothedPitch;
		client.player.setYHeadRot(currentSmoothedYaw);
		client.player.yHeadRotO = currentSmoothedYaw;
		client.player.setYBodyRot(currentSmoothedYaw);
		client.player.yBodyRotO = currentSmoothedYaw;
	}

	static void startTick(Minecraft client) {
		boolean keyLocked = isVictimInputLocked();
		if (keyLocked) {
			if (!wasKeyLocked) {
				KeyMapping.releaseAll();
			}
			if (client.gui.screen() != null && isBlockedScreen(client.gui.screen())) {
				if (client.player != null && client.player.containerMenu != client.player.inventoryMenu) {
					client.player.closeContainer();
				} else {
					client.gui.setScreen(null);
				}
			}
		}
		wasKeyLocked = keyLocked;

		if (client.player == null || client.level == null) {
			targetId = -1;
			isVictimPossessed = false;
			hasVictimLook = false;
			lastSmoothTime = 0L;
			possessedFwd = 0.0F;
			possessedStrafe = 0.0F;
			possessedInputFlags = 0;
			possessedStateFlags = 0;
			clientResyncSeq = 0;
			lastSentCtrlFwd = Float.NaN;
			lastSentCtrlStrafe = Float.NaN;
			lastSentCtrlFlags = -1;
			controllingPlayers = Set.of();
			targetEntities = Set.of();
		} else if (isVictimInputLocked() && hasVictimLook) {
			updateSmoothLook();

			if (client.options.getCameraType() != CameraType.FIRST_PERSON) {
				client.options.setCameraType(CameraType.FIRST_PERSON);
			}
		} else if (targetId >= 0 && !isInFlashbackReplay()) {
			Options options = client.options;
			Entity cameraEntity = client.getCameraEntity();
			Entity expectedTarget = client.level.getEntity(targetId);
			if (expectedTarget != null && expectedTarget != client.player && cameraEntity != expectedTarget) {
				client.setCameraEntity(expectedTarget);
				cameraEntity = expectedTarget;
			}

			if (cameraEntity == null || cameraEntity == client.player || cameraEntity.isRemoved() || cameraEntity.level() != client.level) {
				while (options.keyAttack.consumeClick()) {
				}
				while (options.keyUse.consumeClick()) {
				}
				int flags = 0;
				while (EXIT.consumeClick()) {
					flags |= 64;
				}
				if ((flags & 64) != 0) {
					ClientPlayNetworking.send(new InputPayload(0.0F, 0.0F, client.player.getYRot(), client.player.getXRot(), flags));
				}
				return;
			}

			syncControllerLookFromTarget(cameraEntity);

			boolean hasOpenScreen = client.gui.screen() != null;
			float forwardImpulse = hasOpenScreen ? 0.0F : collectForwardImpulse(options);
			float strafeImpulse = hasOpenScreen ? 0.0F : collectStrafeImpulse(options);
			int flags = hasOpenScreen ? 0 : collectHoldFlags(options);

			boolean controllingPlayer = (targetId >= 0 && cameraEntity instanceof Player && cameraEntity != client.player);
			if (controllingPlayer) {
				if (options.keyInventory.consumeClick()) {
					client.gui.setScreen(new InventoryScreen(client.player));
				}
			} else {
				while (options.keyInventory.consumeClick()) {
					flags |= 32;
				}
				while (options.keyAttack.consumeClick()) {
				}
			}

			while (EXIT.consumeClick()) {
				flags |= 64;
			}

			while (options.keyUse.consumeClick()) {
			}

			lastSentCtrlFwd = forwardImpulse;
			lastSentCtrlStrafe = strafeImpulse;
			lastSentCtrlFlags = flags & 31;
			ClientPlayNetworking.send(new InputPayload(forwardImpulse, strafeImpulse, client.player.getYRot(), client.player.getXRot(), flags));
		}
	}

	public static void syncControllerLookFromTarget(Entity target) {
		if (!initRot || target == null) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}
		float yaw = target.getYRot();
		float pitch = target.getXRot();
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

	public static float collectForwardImpulse(Options options) {
		float forward = 0.0F;
		if (options.keyUp.isDown()) {
			forward++;
		}
		if (options.keyDown.isDown()) {
			forward--;
		}
		return forward;
	}

	public static float collectStrafeImpulse(Options options) {
		float strafe = 0.0F;
		if (options.keyLeft.isDown()) {
			strafe++;
		}
		if (options.keyRight.isDown()) {
			strafe--;
		}
		return strafe;
	}

	private static int collectHoldFlags(Options options) {
		int flags = 0;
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
		return flags;
	}

	/**
	 * Flushes movement/action input mid-tick so initial presses reach the server without waiting up to 50ms.
	 */
	public static void flushControllerInputOnEvent() {
		if (!isControlling()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || client.getConnection() == null || client.gui.screen() != null) {
			return;
		}
		Entity cameraEntity = client.getCameraEntity();
		if (cameraEntity == null || cameraEntity == client.player || cameraEntity.isRemoved() || cameraEntity.level() != client.level) {
			return;
		}
		Options options = client.options;
		float fwd = collectForwardImpulse(options);
		float strafe = collectStrafeImpulse(options);
		int holdFlags = collectHoldFlags(options);
		if (fwd != lastSentCtrlFwd || strafe != lastSentCtrlStrafe || holdFlags != lastSentCtrlFlags) {
			lastSentCtrlFwd = fwd;
			lastSentCtrlStrafe = strafe;
			lastSentCtrlFlags = holdFlags;
			ClientPlayNetworking.send(new InputPayload(fwd, strafe, client.player.getYRot(), client.player.getXRot(), holdFlags));
		}
	}

	static void endTick(Minecraft client) {
		if (isVictimInputLocked() && hasVictimLook && client.player != null) {
			client.player.yRotO = currentSmoothedYaw;
			client.player.xRotO = currentSmoothedPitch;
			client.player.setYRot(currentSmoothedYaw);
			client.player.setXRot(currentSmoothedPitch);
			client.player.setYHeadRot(currentSmoothedYaw);
			client.player.setYBodyRot(currentSmoothedYaw);
		} else if (targetId >= 0 && rotatable && !isInFlashbackReplay() && client.player != null) {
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
				if (cameraEntity instanceof RemotePlayer victim && !cameraEntity.isRemoved() && cameraEntity.level() == client.level) {
					sendControllerMove(victim);
					if (lastControllerLevel != client.level) {
						if (lastControllerLevel != null) {
							client.player.portalEffectIntensity = 0.0F;
							client.player.oPortalEffectIntensity = 0.0F;
							waitPortalExitAfterDimChange = true;
						}
						lastControllerLevel = client.level;
					}
					boolean inPortal = client.level != null && client.level.getBlockStates(victim.getBoundingBox().deflate(1.0E-3))
							.anyMatch(state -> state.getBlock() instanceof Portal portal && portal.getLocalTransition() == Portal.Transition.CONFUSION);
					if (!inPortal) {
						waitPortalExitAfterDimChange = false;
					}
					updatePortalEffect(client, client.player, inPortal && !waitPortalExitAfterDimChange);
				}
			}
		}
	}

	/**
	 * Drives the vanilla portal overlay intensity and trigger sound on a LocalPlayer when controlled/possessed.
	 */
	public static void updatePortalEffect(Minecraft client, LocalPlayer player, boolean inPortal) {
		player.oPortalEffectIntensity = player.portalEffectIntensity;
		float delta = 0.0F;
		if (inPortal) {
			if (player.portalEffectIntensity == 0.0F) {
				client.getSoundManager().play(SimpleSoundInstance.forLocalAmbience(
						SoundEvents.PORTAL_TRIGGER,
						player.getRandom().nextFloat() * 0.4F + 0.8F,
						0.25F
				));
			}
			delta = 0.0125F;
		} else if (player.portalEffectIntensity > 0.0F) {
			delta = -0.05F;
		}
		player.portalEffectIntensity = Mth.clamp(player.portalEffectIntensity + delta, 0.0F, 1.0F);
	}

	/**
	 * Performs real-time controller click raycasting, local swing feedback, and vanilla cooldown reset when possessing a player.
	 */
	public static void handleControllerStartAttack() {
		if (!isControlling()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || client.getConnection() == null || client.gui.screen() != null) {
			return;
		}
		if (!(client.getCameraEntity() instanceof RemotePlayer victim) || victim.isRemoved() || victim.level() != client.level) {
			return;
		}
		if (victim.isUsingItem() || client.player.isHandsBusy() || client.player.isSpectator()) {
			return;
		}

		ItemStack mainHand = client.player.getMainHandItem();
		if (!mainHand.isItemEnabled(client.level.enabledFeatures())
				|| client.player.cannotAttackWithItem(mainHand, 0)
				|| mainHand.get(DataComponents.PIERCING_WEAPON) != null) {
			return;
		}

		float yaw = client.player.getYRot();
		float pitch = Mth.clamp(client.player.getXRot(), -90.0F, 90.0F);
		victim.setYRot(yaw);
		victim.setXRot(pitch);
		victim.setYHeadRot(yaw);
		victim.setYBodyRot(yaw);

		HitResult hit = client.player.raycastHitResult(1.0F, victim);
		if (hit instanceof EntityHitResult entityHit) {
			Entity target = entityHit.getEntity();
			AttackRange attackRange = mainHand.get(DataComponents.ATTACK_RANGE);
			if (attackRange != null && !attackRange.isInRange(victim, hit.getLocation())) {
				triggerLocalAttackSwing(client, victim, -1);
				return;
			}
			int targetIdToSend = (target != client.player && target != victim && !(target instanceof Mannequin))
					? target.getId()
					: -1;
			triggerLocalAttackSwing(client, victim, targetIdToSend);
			return;
		}

		if (hit instanceof BlockHitResult blockHit && !client.level.getBlockState(blockHit.getBlockPos()).isAir()) {
			// Non-air block clicks are driven continuously by InputPayload + Drive.tickPlayerAttack.
			return;
		}

		triggerLocalAttackSwing(client, victim, -1);
	}

	private static void triggerLocalAttackSwing(Minecraft client, RemotePlayer victim, int targetEntityId) {
		client.player.swing(InteractionHand.MAIN_HAND);
		victim.swing(InteractionHand.MAIN_HAND);
		client.player.resetAttackStrengthTicker();
		if (victim.swingTime == -1) {
			pendingLocalAttackSwings = Math.min(pendingLocalAttackSwings + 1, 8);
			localAttackSwingExpiryMs = System.currentTimeMillis() + 500L;
		}
		sendControllerMove(victim);
		ClientPlayNetworking.send(new ControllerAttackPayload(targetEntityId));
	}

	public static boolean shouldConsumeServerSwingEcho(Entity entity) {
		if (pendingLocalAttackSwings <= 0 || !isControlling()) {
			return false;
		}
		if (System.currentTimeMillis() > localAttackSwingExpiryMs) {
			pendingLocalAttackSwings = 0;
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.getCameraEntity() != entity) {
			return false;
		}
		pendingLocalAttackSwings--;
		return true;
	}

	private static void sendControllerMove(RemotePlayer victim) {
		Vec3 vel = victim.getDeltaMovement();
		ClientPlayNetworking.send(new ControllerMovePayload(
				victim.getX(), victim.getY(), victim.getZ(),
				(float) vel.x, (float) vel.y, (float) vel.z,
				victim.getYRot(), Mth.clamp(victim.getXRot(), -90.0F, 90.0F),
				encodePlayerStateFlags(victim),
				clientResyncSeq
		));
	}

	private static int encodePlayerStateFlags(Player player) {
		int flags = 0;
		if (player.onGround()) flags |= ControllerMovePayload.FLAG_ON_GROUND;
		if (player.horizontalCollision) flags |= ControllerMovePayload.FLAG_HORIZONTAL_COLLISION;
		if (player.isSprinting()) flags |= ControllerMovePayload.FLAG_SPRINTING;
		if (player.isShiftKeyDown()) flags |= ControllerMovePayload.FLAG_SHIFT_KEY_DOWN;
		if (player.isSwimming()) flags |= ControllerMovePayload.FLAG_SWIMMING;
		if (player.isFallFlying()) flags |= ControllerMovePayload.FLAG_FALL_FLYING;
		return flags;
	}

	public static boolean isBlockedScreen(Screen screen) {
		if (screen == null) return false;

		if (screen instanceof DeathScreen
				|| screen instanceof DisconnectedScreen
				|| screen instanceof LevelLoadingScreen
				|| screen instanceof WinScreen) {
			return false;
		}

		return true;
	}
}
