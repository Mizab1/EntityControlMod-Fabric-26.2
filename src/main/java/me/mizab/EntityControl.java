package me.mizab;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import me.mizab.network.payload.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

public class EntityControl implements ModInitializer {
	public static final String ID = "entity-control";
	public static volatile Predicate<UUID> clientControllingCheck = uuid -> false;
	public static ServerPlayer menuRedirectController = null;
	static final Map<UUID, Session> SESSIONS = new HashMap<>();

	public static void copyInventory(Inventory from, Inventory to) {
		for (int i = 0; i < from.getContainerSize() && i < to.getContainerSize(); i++) {
			to.setItem(i, from.getItem(i).copy());
		}
	}

	public static List<ItemStack> saveInventory(Inventory inv) {
		List<ItemStack> list = new ArrayList<>(inv.getContainerSize());
		for (int i = 0; i < inv.getContainerSize(); i++) {
			list.add(inv.getItem(i).copy());
		}
		return list;
	}

	public static void restoreInventory(List<ItemStack> saved, int selectedSlot, Inventory inv) {
		for (int i = 0; i < saved.size() && i < inv.getContainerSize(); i++) {
			inv.setItem(i, saved.get(i).copy());
		}
		inv.setSelectedSlot(selectedSlot);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(InputPayload.TYPE, InputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StatePayload.TYPE, StatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HungerPayload.TYPE, HungerPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PossessedPayload.TYPE, PossessedPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PossessedLookPayload.TYPE, PossessedLookPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PossessedInputPayload.TYPE, PossessedInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ControllingPlayersPayload.TYPE, ControllingPlayersPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(InputPayload.TYPE, (payload, context) -> onInput(context.player(), payload));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		ServerPlayConnectionEvents.JOIN.register(
				(handler, sender, server) -> sender.sendPacket(new ControllingPlayersPayload(List.copyOf(SESSIONS.keySet())))
		);
		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> end(server, handler.getPlayer().getUUID(), handler.getPlayer(), null)
		);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID controllerUuid : new ArrayList<>(SESSIONS.keySet())) {
				end(server, controllerUuid, null, null);
			}
		});
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
				Commands.literal("control")
						.then(Commands.literal("stop").executes(context -> {
							ServerPlayer player = context.getSource().getPlayerOrException();
							if (!SESSIONS.containsKey(player.getUUID())) {
								context.getSource().sendFailure(Component.literal("You are not controlling anyone."));
								return 0;
							}
							end(context.getSource().getServer(), player.getUUID(), player, "Control ended.");
							return 1;
						}))
						.then(
								Commands.argument("target", EntityArgument.entity())
										.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
										.executes(context -> {
											ServerPlayer player = context.getSource().getPlayerOrException();
											Entity targetEntity = EntityArgument.getEntity(context, "target");
											String errorMessage = start(context.getSource().getServer(), player, targetEntity);
											if (errorMessage != null) {
												context.getSource().sendFailure(Component.literal(errorMessage));
												return 0;
											}
											return 1;
										})
						)
		);
	}

	static ServerPlayer player(MinecraftServer server, UUID playerUuid) {
		return server.getPlayerList().getPlayer(playerUuid);
	}

	public static Entity find(MinecraftServer server, UUID entityUuid) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(entityUuid);
			if (entity != null) {
				return entity;
			}
		}
		return null;
	}

	public static Session getSession(UUID controllerUuid) {
		return SESSIONS.get(controllerUuid);
	}

	public static boolean inventoriesEqual(Inventory a, Inventory b) {
		if (a.getContainerSize() != b.getContainerSize()) {
			return false;
		}
		for (int i = 0; i < a.getContainerSize(); i++) {
			if (!ItemStack.matches(a.getItem(i), b.getItem(i))) {
				return false;
			}
		}
		return true;
	}

	public static boolean isControlling(UUID playerUuid) {
		return SESSIONS.containsKey(playerUuid);
	}

	public static boolean isControlling(Object entity) {
		if (!(entity instanceof Player player)) {
			return false;
		}
		if (player.level().isClientSide()) {
			return clientControllingCheck.test(player.getUUID());
		}
		return SESSIONS.containsKey(player.getUUID());
	}

	static void broadcastControllers(MinecraftServer server) {
		ControllingPlayersPayload payload = new ControllingPlayersPayload(List.copyOf(SESSIONS.keySet()));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, ControllingPlayersPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	public static void sendEmptyEquipment(ServerPlayer player) {
		List<Pair<EquipmentSlot, ItemStack>> emptySlots = new ArrayList<>();
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			emptySlots.add(Pair.of(slot, ItemStack.EMPTY));
		}
		((ServerLevel) player.level()).getChunkSource().sendToTrackingPlayers(player, new ClientboundSetEquipmentPacket(player.getId(), emptySlots));
	}

	public static void sendRealEquipment(ServerPlayer player) {
		List<Pair<EquipmentSlot, ItemStack>> realSlots = new ArrayList<>();
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			realSlots.add(Pair.of(slot, player.getItemBySlot(slot).copy()));
		}
		((ServerLevel) player.level()).getChunkSource().sendToTrackingPlayers(player, new ClientboundSetEquipmentPacket(player.getId(), realSlots));
	}


	public static boolean isTarget(UUID entityUuid) {
		for (Session session : SESSIONS.values()) {
			if (session.target.equals(entityUuid)) {
				return true;
			}
		}
		return false;
	}

	public static void syncVictimPickup(ServerPlayer victimPlayer) {
		for (Session session : SESSIONS.values()) {
			if (session.target.equals(victimPlayer.getUUID())) {
				ServerPlayer controller = player(victimPlayer.level().getServer(), session.controller);
				if (controller != null) {
					copyInventory(victimPlayer.getInventory(), controller.getInventory());
					controller.inventoryMenu.broadcastChanges();
					session.lastControllerChangeCount = controller.getInventory().getTimesChanged();
					session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
				}
				break;
			}
		}
	}

	static String start(MinecraftServer server, ServerPlayer player, Entity targetEntity) {
		if (SESSIONS.containsKey(player.getUUID())) {
			return "You are already controlling someone (/control stop to quit).";
		}

		if (!(targetEntity instanceof LivingEntity livingTarget)) {
			return "Invalid target (must be a player or a mob).";
		}

		if (livingTarget == player) {
			return "You cannot control yourself.";
		}

		if (livingTarget instanceof Mannequin || livingTarget instanceof ArmorStand || livingTarget instanceof EnderDragon) {
			return "This entity cannot be controlled.";
		}

		if (!livingTarget.isAlive()) {
			return "Target is dead.";
		}

		if (isTarget(livingTarget.getUUID()) || SESSIONS.containsKey(livingTarget.getUUID())) {
			return "This target is already being controlled.";
		}

		ServerLevel bodyLevel = player.level();
		Session session = new Session(
				player.getUUID(),
				livingTarget.getUUID(),
				bodyLevel.dimension(),
				player.getX(),
				player.getY(),
				player.getZ(),
				player.getYRot(),
				player.getXRot()
		);
		session.yaw = livingTarget.getYRot();
		session.pitch = livingTarget.getXRot();
		session.wasInvulnerable = player.isInvulnerable();

		if (livingTarget instanceof Mob mobTarget) {
			session.wasNoAi = mobTarget.isNoAi();
			mobTarget.setNoAi(true);
		}

		SESSIONS.put(player.getUUID(), session);
		broadcastControllers(server);
		spawnBody(server, bodyLevel, player, session);
		player.closeContainer();
		player.setInvulnerable(true);
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
		sendEmptyEquipment(player);
		player.setCamera(livingTarget);
		ServerPlayNetworking.send(player, new StatePayload(livingTarget.getId(), true));
		if (bodyLevel != livingTarget.level()) {
			session.pendingCameraSync = true;
		}

		if (livingTarget instanceof ServerPlayer targetPlayer) {
			session.savedControllerInventory = saveInventory(player.getInventory());
			session.savedControllerSelectedSlot = player.getInventory().getSelectedSlot();
			copyInventory(targetPlayer.getInventory(), player.getInventory());
			player.inventoryMenu.broadcastChanges();
			session.lastControllerChangeCount = player.getInventory().getTimesChanged();
			session.lastVictimChangeCount = targetPlayer.getInventory().getTimesChanged();
			FoodData food = targetPlayer.getFoodData();
			ServerPlayNetworking.send(player, new HungerPayload(food.getFoodLevel(), food.getSaturationLevel()));
			session.lastVictimFoodLevel = food.getFoodLevel();
			session.lastVictimSaturation = food.getSaturationLevel();
			if (ServerPlayNetworking.canSend(targetPlayer, PossessedInputPayload.TYPE)) {
				ServerPlayNetworking.send(targetPlayer, new PossessedPayload(true));
				ServerPlayNetworking.send(targetPlayer, new PossessedLookPayload(session.yaw, session.pitch));
				ServerPlayNetworking.send(targetPlayer, new PossessedInputPayload(0.0F, 0.0F, 0));
				session.lastSentVictimYaw = session.yaw;
				session.lastSentVictimPitch = session.pitch;
				session.lastSentVictimFwd = 0.0F;
				session.lastSentVictimStrafe = 0.0F;
				session.lastSentVictimInputFlags = 0;
			}
			targetPlayer.getInventory().setSelectedSlot(session.savedControllerSelectedSlot);
			targetPlayer.connection.send(new ClientboundSetHeldSlotPacket(session.savedControllerSelectedSlot));
			session.lastVictimSelectedSlot = session.savedControllerSelectedSlot;
			targetPlayer.sendSystemMessage(Component.literal("Someone is taking control of your body..."));
		}

		return null;
	}

	static void spawnBody(MinecraftServer server, ServerLevel level, ServerPlayer player, Session session) {
		try {
			level.setChunkForced((int) Math.floor(session.bodyX) >> 4, (int) Math.floor(session.bodyZ) >> 4, true);
			int[] uuidIntArray = UUIDUtil.uuidToIntArray(player.getUUID());
			String command = String.format(
					Locale.ROOT,
					"summon minecraft:mannequin %.3f %.3f %.3f {profile:{name:\"%s\"},immovable:1b,Invulnerable:1b,hide_description:1b,Tags:[\"%s\"],Rotation:[%.1ff,0.0f]}",
					session.bodyX,
					session.bodyY,
					session.bodyZ,
					player.getName().getString(),
					session.tag,
					session.bodyYaw
			);
			server.getCommands().performPrefixedCommand(
					server.createCommandSourceStack().withLevel(level).withSuppressedOutput(),
					command
			);
		} catch (Exception ignored) {
		}
	}

	static void removeBody(MinecraftServer server, Session session) {
		ServerLevel level = server.getLevel(session.bodyDim);
		if (level != null) {
			AABB box = new AABB(session.bodyX - 2.0, session.bodyY - 2.0, session.bodyZ - 2.0, session.bodyX + 2.0, session.bodyY + 3.0, session.bodyZ + 2.0);
			for (Mannequin mannequin : level.getEntitiesOfClass(Mannequin.class, box, entity -> entity.entityTags().contains(session.tag))) {
				mannequin.discard();
			}
			level.setChunkForced((int) Math.floor(session.bodyX) >> 4, (int) Math.floor(session.bodyZ) >> 4, false);
		}
	}

	static void end(MinecraftServer server, UUID controllerUuid, ServerPlayer knownPlayer, String message) {
		Session session = SESSIONS.remove(controllerUuid);
		if (session != null) {
			broadcastControllers(server);
			ServerPlayer player = knownPlayer != null ? knownPlayer : player(server, controllerUuid);
			Entity targetEntity = find(server, session.target);
			if (targetEntity instanceof Mob mobTarget) {
				mobTarget.setNoAi(session.wasNoAi);
			}

			if (targetEntity instanceof ServerPlayer victimPlayer) {
				Drive.abortBreaking((ServerLevel) victimPlayer.level(), victimPlayer, session);
				victimPlayer.removeEffect(MobEffects.SLOWNESS);
				if (ServerPlayNetworking.canSend(victimPlayer, PossessedInputPayload.TYPE)) {
					ServerPlayNetworking.send(victimPlayer, new PossessedInputPayload(0.0F, 0.0F, 0));
					ServerPlayNetworking.send(victimPlayer, new PossessedPayload(false));
				} else {
					victimPlayer.xxa = 0.0F;
					victimPlayer.zza = 0.0F;
					victimPlayer.setJumping(false);
					victimPlayer.setShiftKeyDown(false);
					victimPlayer.setSprinting(false);
				}
				victimPlayer.sendSystemMessage(Component.literal("You regain control of your body."));
			}

			if (session.savedControllerInventory != null) {
				if (targetEntity instanceof ServerPlayer victimPlayer && player != null) {
					copyInventory(player.getInventory(), victimPlayer.getInventory());
					victimPlayer.inventoryMenu.broadcastChanges();
				}
				if (player != null) {
					restoreInventory(session.savedControllerInventory, session.savedControllerSelectedSlot, player.getInventory());
					player.inventoryMenu.broadcastChanges();
				}
				session.savedControllerInventory = null;
			}

			removeBody(server, session);
			if (player != null) {
				player.closeContainer();
				player.removeEffect(MobEffects.INVISIBILITY);
				sendRealEquipment(player);
				player.setInvulnerable(session.wasInvulnerable);
				ServerLevel bodyLevel = server.getLevel(session.bodyDim);
				if (bodyLevel != null) {
					player.teleportTo(bodyLevel, session.bodyX, session.bodyY, session.bodyZ, Set.of(), session.bodyYaw, session.bodyPitch, true);
				}

				player.setCamera(null);
				if (player.connection != null) {
					ServerPlayNetworking.send(player, new StatePayload(-1, false));
				}

				if (message != null) {
					player.sendSystemMessage(Component.literal(message));
				}
			}
		}
	}

	static void onInput(ServerPlayer player, InputPayload input) {
		Session session = SESSIONS.get(player.getUUID());
		if (session != null
				&& Float.isFinite(input.fwd())
				&& Float.isFinite(input.strafe())
				&& Float.isFinite(input.yaw())
				&& Float.isFinite(input.pitch())) {
			session.fwd = Math.max(-1.0F, Math.min(1.0F, input.fwd()));
			session.strafe = Math.max(-1.0F, Math.min(1.0F, input.strafe()));
			session.yaw = input.yaw();
			session.pitch = Math.max(-90.0F, Math.min(90.0F, input.pitch()));
			session.flags = input.flags();

			MinecraftServer server = player.level().getServer();
			if (find(server, session.target) instanceof ServerPlayer victimPlayer) {
				pushVictim(victimPlayer, session, false);
			}

			if ((input.flags() & 64) != 0) {
				end(server, player.getUUID(), player, "Control ended.");
			} else if ((input.flags() & 32) != 0 && find(server, session.target) instanceof LivingEntity livingEntity) {
				openInventory(player, livingEntity);
			}
		}
	}

	static void openInventory(ServerPlayer player, LivingEntity targetEntity) {
		if (targetEntity instanceof ServerPlayer) {
			return;
		}
		Component title = Component.literal("Equipment of ").append(targetEntity.getName());
		EquipContainer equipContainer = new EquipContainer(targetEntity, false);
		player.openMenu(new SimpleMenuProvider((containerId, playerInventory, playerEntity) -> new ChestMenu(MenuType.GENERIC_9x1, containerId, playerInventory, equipContainer, 1), title));
	}

	void tick(MinecraftServer server) {
		for (Session session : new ArrayList<>(SESSIONS.values())) {
			ServerPlayer controllerPlayer = player(server, session.controller);
			if (controllerPlayer == null) {
				end(server, session.controller, null, null);
			} else if (find(server, session.target) instanceof LivingEntity targetEntity && targetEntity.isAlive()) {
				if (controllerPlayer.getCamera() != targetEntity || controllerPlayer.level() != targetEntity.level()) {
					if (controllerPlayer.level() != targetEntity.level()) {
						controllerPlayer.setCamera(null);
					}
					controllerPlayer.setCamera(targetEntity);
					ServerPlayNetworking.send(controllerPlayer, new StatePayload(targetEntity.getId(), true));
					session.pendingCameraSync = true;
				} else if (session.pendingCameraSync && controllerPlayer.connection != null && controllerPlayer.connection.hasClientLoaded()) {
					controllerPlayer.connection.send(new ClientboundSetCameraPacket(targetEntity));
					ServerPlayNetworking.send(controllerPlayer, new StatePayload(targetEntity.getId(), true));
					session.pendingCameraSync = false;
				}

				if (server.getTickCount() % 10 == 0) {
					controllerPlayer.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
				}

				ServerLevel targetLevel = (ServerLevel) targetEntity.level();
				if (targetEntity instanceof ServerPlayer victimPlayer) {
					pushVictim(victimPlayer, session, true);
					FoodData food = victimPlayer.getFoodData();
					int foodLevel = food.getFoodLevel();
					float saturation = food.getSaturationLevel();
					if (foodLevel != session.lastVictimFoodLevel || Math.abs(saturation - session.lastVictimSaturation) > 0.05f) {
						ServerPlayNetworking.send(controllerPlayer, new HungerPayload(foodLevel, saturation));
						session.lastVictimFoodLevel = foodLevel;
						session.lastVictimSaturation = saturation;
					}

					int controllerSlot = controllerPlayer.getInventory().getSelectedSlot();
					if (session.lastVictimSelectedSlot != controllerSlot || victimPlayer.getInventory().getSelectedSlot() != controllerSlot) {
						victimPlayer.getInventory().setSelectedSlot(controllerSlot);
						victimPlayer.connection.send(new ClientboundSetHeldSlotPacket(controllerSlot));
						session.lastVictimSelectedSlot = controllerSlot;
					}

					int victimChanges = victimPlayer.getInventory().getTimesChanged();
					int controllerChanges = controllerPlayer.getInventory().getTimesChanged();
					if (victimChanges != session.lastVictimChangeCount) {
						copyInventory(victimPlayer.getInventory(), controllerPlayer.getInventory());
						controllerPlayer.inventoryMenu.broadcastChanges();
						session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
						session.lastControllerChangeCount = controllerPlayer.getInventory().getTimesChanged();
					} else if (controllerChanges != session.lastControllerChangeCount) {
						copyInventory(controllerPlayer.getInventory(), victimPlayer.getInventory());
						victimPlayer.inventoryMenu.broadcastChanges();
						session.lastControllerChangeCount = controllerPlayer.getInventory().getTimesChanged();
						session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
					} else if (!inventoriesEqual(controllerPlayer.getInventory(), victimPlayer.getInventory())) {
						copyInventory(victimPlayer.getInventory(), controllerPlayer.getInventory());
						controllerPlayer.inventoryMenu.broadcastChanges();
						session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
						session.lastControllerChangeCount = controllerPlayer.getInventory().getTimesChanged();
					}
				} else {
					Drive.drive(targetLevel, targetEntity, session);
				}

				if (session.attackCd > 0) {
					session.attackCd--;
				}

				if (session.useCd > 0) {
					session.useCd--;
				}

				if (targetEntity instanceof ServerPlayer victimPlayer) {
					Drive.tickPlayerAttack(targetLevel, victimPlayer, controllerPlayer, session);
				} else if (session.attack() && session.attackCd <= 0) {
					Drive.attack(targetLevel, targetEntity, controllerPlayer, session);
					session.attackCd = 8;
				}

				if (session.use() && session.useCd <= 0) {
					Drive.use(targetLevel, targetEntity, controllerPlayer, session);
					session.useCd = targetEntity instanceof ServerPlayer ? 4 : 8;
				}
			} else {
				end(server, session.controller, controllerPlayer, "The target is no longer available: control ended.");
			}
		}
	}

	static void pushVictim(ServerPlayer victimPlayer, Session session, boolean fromTick) {
		victimPlayer.setYRot(session.yaw);
		victimPlayer.setXRot(session.pitch);
		victimPlayer.setYHeadRot(session.yaw);
		victimPlayer.setYBodyRot(session.yaw);

		if (ServerPlayNetworking.canSend(victimPlayer, PossessedInputPayload.TYPE)) {
			if (Float.isNaN(session.lastSentVictimYaw)
					|| Math.abs(session.yaw - session.lastSentVictimYaw) > 0.01F
					|| Math.abs(session.pitch - session.lastSentVictimPitch) > 0.01F) {
				ServerPlayNetworking.send(victimPlayer, new PossessedLookPayload(session.yaw, session.pitch));
				session.lastSentVictimYaw = session.yaw;
				session.lastSentVictimPitch = session.pitch;
			}

			int moveFlags = session.flags & 7;
			if (Float.isNaN(session.lastSentVictimFwd)
					|| session.fwd != session.lastSentVictimFwd
					|| session.strafe != session.lastSentVictimStrafe
					|| moveFlags != session.lastSentVictimInputFlags) {
				ServerPlayNetworking.send(victimPlayer, new PossessedInputPayload(session.fwd, session.strafe, moveFlags));
				session.lastSentVictimFwd = session.fwd;
				session.lastSentVictimStrafe = session.strafe;
				session.lastSentVictimInputFlags = moveFlags;
			}
			return;
		}

		driveServerPlayer(victimPlayer, session, fromTick);
	}

	static void driveServerPlayer(ServerPlayer victimPlayer, Session session, boolean fromTick) {
		float strafe = session.strafe;
		float fwd = session.fwd;
		float lenSq = strafe * strafe + fwd * fwd;
		if (lenSq > 1.0E-4F) {
			float invLen = (float) (1.0 / Math.sqrt(lenSq));
			strafe *= invLen;
			fwd *= invLen;
		} else {
			strafe = 0.0F;
			fwd = 0.0F;
		}

		boolean sneaking = session.sneak() && !victimPlayer.getAbilities().flying;
		victimPlayer.setShiftKeyDown(sneaking);
		if (sneaking) {
			float sneakSpeed = (float) victimPlayer.getAttributeValue(Attributes.SNEAKING_SPEED);
			strafe *= sneakSpeed;
			fwd *= sneakSpeed;
		}

		if (victimPlayer.isUsingItem() && !victimPlayer.isPassenger()) {
			strafe *= 0.2F;
			fwd *= 0.2F;
		}

		boolean canSprint = session.sprint()
				&& session.fwd > 0.0F
				&& !sneaking
				&& !victimPlayer.isUsingItem()
				&& (!victimPlayer.horizontalCollision || victimPlayer.minorHorizontalCollision)
				&& (victimPlayer.getFoodData().getFoodLevel() > 6 || victimPlayer.getAbilities().mayfly);
		victimPlayer.setSprinting(canSprint);

		victimPlayer.xxa = strafe;
		victimPlayer.zza = fwd;
		victimPlayer.setJumping(session.jump());

		if (fromTick) {
			if (victimPlayer.getAbilities().flying) {
				int vertical = (session.jump() ? 1 : 0) - (session.sneak() ? 1 : 0);
				if (vertical != 0) {
					victimPlayer.setDeltaMovement(victimPlayer.getDeltaMovement().add(0.0, vertical * victimPlayer.getAbilities().getFlyingSpeed() * 3.0F, 0.0));
				}
			} else if (victimPlayer.isInWater() && session.sneak() && victimPlayer.isAffectedByFluids()) {
				victimPlayer.setDeltaMovement(victimPlayer.getDeltaMovement().add(0.0, -0.04F, 0.0));
			}
		}
	}
}
