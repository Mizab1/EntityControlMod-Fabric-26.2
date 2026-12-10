package me.mizab.entitycontrol;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import me.mizab.entitycontrol.effect.ModEffects;
import me.mizab.entitycontrol.network.payload.*;
import me.mizab.entitycontrol.potion.ModPotions;
import me.mizab.entitycontrol.registries.ModPotionRecipes;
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
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class EntityControl implements ModInitializer {
	public static final String ID = "entity-control";
	public static final Logger LOGGER = LoggerFactory.getLogger(ID);

	public static volatile Predicate<UUID> clientControllingCheck = uuid -> false;
	public static volatile Predicate<UUID> clientTargetCheck = uuid -> false;
	public static volatile BooleanSupplier clientPossessedCheck = () -> false;
	public static ServerPlayer menuRedirectController = null;
	static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

	public static void copyInventory(Inventory from, Inventory to) {
		for (int i = 0; i < from.getContainerSize() && i < to.getContainerSize(); i++) {
			ItemStack src = from.getItem(i);
			if (!ItemStack.matches(src, to.getItem(i))) {
				to.setItem(i, src.copy());
			}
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
		PayloadTypeRegistry.serverboundPlay().register(OpenMenuPayload.TYPE, OpenMenuPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ControllerMovePayload.TYPE, ControllerMovePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ControllerAttackPayload.TYPE, ControllerAttackPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StatePayload.TYPE, StatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HungerPayload.TYPE, HungerPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PossessedPayload.TYPE, PossessedPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PossessedLookPayload.TYPE, PossessedLookPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PossessedInputPayload.TYPE, PossessedInputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PossessedPosPayload.TYPE, PossessedPosPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ControllerResyncPayload.TYPE, ControllerResyncPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ControllingPlayersPayload.TYPE, ControllingPlayersPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(InputPayload.TYPE, (payload, context) -> onInput(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(OpenMenuPayload.TYPE, (payload, context) -> openMenu(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(ControllerMovePayload.TYPE, (payload, context) -> onControllerMove(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(ControllerAttackPayload.TYPE, (payload, context) -> onControllerAttack(context.player(), payload));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		ServerPlayConnectionEvents.JOIN.register(
				(handler, sender, server) -> sender.sendPacket(createControllersPayload())
		);
		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> end(server, handler.getPlayer().getUUID(), handler.getPlayer(), null)
		);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID controllerUuid : new ArrayList<>(SESSIONS.keySet())) {
				end(server, controllerUuid, null, null);
			}
		});

		ModPotions.registerPotions();
		ModPotionRecipes.registerPotionsRecipes();
		ModEffects.registerEffects();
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

	static ControllingPlayersPayload createControllersPayload() {
		List<UUID> controllers = List.copyOf(SESSIONS.keySet());
		List<UUID> targets = SESSIONS.values().stream().map(session -> session.target).toList();
		return new ControllingPlayersPayload(controllers, targets);
	}

	static void broadcastControllers(MinecraftServer server) {
		ControllingPlayersPayload payload = createControllersPayload();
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

	public static boolean isTargetEntity(Entity entity) {
		if (entity == null) {
			return false;
		}
		if (entity.level().isClientSide()) {
			return clientTargetCheck.test(entity.getUUID());
		}
		return isTarget(entity.getUUID());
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
		for (MobEffectInstance effect : player.getActiveEffects()) {
			session.appliedEffects.add(new MobEffectInstance(effect));
		}

		if (livingTarget instanceof Mob mobTarget) {
			session.wasNoAi = mobTarget.isNoAi();
			mobTarget.setNoAi(true);
		}

		if (livingTarget.isPassenger()) {
			livingTarget.stopRiding();
		}
		if (livingTarget instanceof ServerPlayer targetPlayer && targetPlayer.isSleeping()) {
			targetPlayer.stopSleepInBed(true, true);
		}
		livingTarget.setDeltaMovement(Vec3.ZERO);

		SESSIONS.put(player.getUUID(), session);
		broadcastControllers(server);
		spawnBody(server, bodyLevel, player, session);
		player.closeContainer();
		player.setInvulnerable(true);
		player.removeAllEffects();
		player.addTag("controller");
		livingTarget.addTag("victim");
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
			ServerPlayNetworking.send(targetPlayer, new PossessedPayload(true));
			ServerPlayNetworking.send(targetPlayer, new PossessedLookPayload(session.yaw, session.pitch));
			ServerPlayNetworking.send(targetPlayer, new PossessedInputPayload(0.0F, 0.0F, 0));
			session.lastSentVictimYaw = session.yaw;
			session.lastSentVictimPitch = session.pitch;
			session.lastSentVictimFwd = 0.0F;
			session.lastSentVictimStrafe = 0.0F;
			session.lastSentVictimInputFlags = 0;
			int victimSlot = targetPlayer.getInventory().getSelectedSlot();
			player.getInventory().setSelectedSlot(victimSlot);
			if (player.connection != null) {
				player.connection.send(new ClientboundSetHeldSlotPacket(victimSlot));
			}
			session.lastVictimSelectedSlot = victimSlot;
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
			if (targetEntity == null) {
				targetEntity = player(server, session.target);
			}
			if (targetEntity instanceof Mob mobTarget) {
				mobTarget.setNoAi(session.wasNoAi);
			}

			if (targetEntity instanceof ServerPlayer victimPlayer) {
				if (victimPlayer.level() instanceof ServerLevel victimLevel) {
					Drive.abortBreaking(victimLevel, victimPlayer, session);
				}
				if (victimPlayer.connection != null) {
					ServerPlayNetworking.send(victimPlayer, new PossessedInputPayload(0.0F, 0.0F, 0));
					ServerPlayNetworking.send(victimPlayer, new PossessedPayload(false));
				}
				victimPlayer.sendSystemMessage(Component.literal("You regain control of your body."));
			}

			if (player != null) {
				player.closeContainer();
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

			if (player != null) {
				ServerLevel bodyLevel = server.getLevel(session.bodyDim);
				if (bodyLevel != null) {
					player.teleportTo(bodyLevel, session.bodyX, session.bodyY, session.bodyZ, Set.of(), session.bodyYaw, session.bodyPitch, true);
				}
				player.setCamera(null);
				removeBody(server, session);

				player.removeAllEffects();
				player.removeTag("controller");
				if (targetEntity != null) targetEntity.removeTag("victim");
				player.setInvulnerable(session.wasInvulnerable);
				player.clearFire();
				for (MobEffectInstance effect : session.appliedEffects) {
					player.addEffect(new MobEffectInstance(effect));
				}
				if (!player.hasEffect(MobEffects.INVISIBILITY)) {
					player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 10, 0, false, false, false));
				}
				sendRealEquipment(player);

				if (player.connection != null) {
					ServerPlayNetworking.send(player, new StatePayload(-1, false));
				}

				if (message != null) {
					player.sendSystemMessage(Component.literal(message));
				}
			} else {
				removeBody(server, session);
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
			session.yaw = Mth.wrapDegrees(input.yaw());
			session.pitch = Math.max(-90.0F, Math.min(90.0F, Mth.wrapDegrees(input.pitch())));
			session.flags = input.flags();

			MinecraftServer server = player.level().getServer();
			if (find(server, session.target) instanceof ServerPlayer victimPlayer) {
				pushVictim(victimPlayer, session);
			}

			if ((input.flags() & 64) != 0) {
				end(server, player.getUUID(), player, "Control ended.");
			} else if ((input.flags() & 32) != 0 && find(server, session.target) instanceof LivingEntity livingEntity) {
				openInventory(player, livingEntity);
			}
		}
	}

	/**
	 * Applies controller-simulated movement to the possessed ServerPlayer after validating displacement and resync sequence.
	 */
	static void onControllerMove(ServerPlayer controller, ControllerMovePayload payload) {
		Session session = SESSIONS.get(controller.getUUID());
		if (session == null
				|| !Double.isFinite(payload.x())
				|| !Double.isFinite(payload.y())
				|| !Double.isFinite(payload.z())
				|| !Float.isFinite(payload.vx())
				|| !Float.isFinite(payload.vy())
				|| !Float.isFinite(payload.vz())
				|| !Float.isFinite(payload.yaw())
				|| !Float.isFinite(payload.pitch())) {
			return;
		}
		if (payload.resyncSeq() != session.resyncSeq) {
			return;
		}

		MinecraftServer server = controller.level().getServer();
		if (!(find(server, session.target) instanceof ServerPlayer victimPlayer) || !victimPlayer.isAlive()) {
			return;
		}
		if (victimPlayer.level() != controller.level()) {
			sendControllerResync(controller, session, victimPlayer, true);
			return;
		}

		if (victimPlayer.isPassenger()) {
			victimPlayer.stopRiding();
		}
		if (victimPlayer.isSleeping()) {
			victimPlayer.stopSleepInBed(true, true);
		}

		double prevX = victimPlayer.getX();
		double prevY = victimPlayer.getY();
		double prevZ = victimPlayer.getZ();
		double dx = payload.x() - prevX;
		double dy = payload.y() - prevY;
		double dz = payload.z() - prevZ;
		double distSq = dx * dx + dy * dy + dz * dz;
		double maxSq = (victimPlayer.isFallFlying() ? 300.0 : 100.0) + victimPlayer.getDeltaMovement().lengthSqr() * 4.0 + 16.0;
		if (distSq > maxSq) {
			sendControllerResync(controller, session, victimPlayer, true);
			return;
		}

		int stateFlags = payload.stateFlags();
		boolean wasOnGround = victimPlayer.onGround();
		boolean onGround = (stateFlags & ControllerMovePayload.FLAG_ON_GROUND) != 0;
		boolean horizontalCollision = (stateFlags & ControllerMovePayload.FLAG_HORIZONTAL_COLLISION) != 0;
		boolean sprinting = (stateFlags & ControllerMovePayload.FLAG_SPRINTING) != 0;
		boolean shiftKeyDown = (stateFlags & ControllerMovePayload.FLAG_SHIFT_KEY_DOWN) != 0;
		boolean swimming = (stateFlags & ControllerMovePayload.FLAG_SWIMMING) != 0;
		boolean fallFlying = (stateFlags & ControllerMovePayload.FLAG_FALL_FLYING) != 0;

		float yaw = Mth.wrapDegrees(payload.yaw());
		float pitch = Mth.clamp(Mth.wrapDegrees(payload.pitch()), -90.0F, 90.0F);
		session.yaw = yaw;
		session.pitch = pitch;

		if (wasOnGround && !onGround && dy > 0.0) {
			victimPlayer.jumpFromGround();
		}

		victimPlayer.absSnapTo(payload.x(), payload.y(), payload.z(), yaw, pitch);
		victimPlayer.setYHeadRot(yaw);
		victimPlayer.setYBodyRot(yaw);
		victimPlayer.setDeltaMovement(payload.vx(), payload.vy(), payload.vz());
		victimPlayer.setSprinting(sprinting);
		victimPlayer.setShiftKeyDown(shiftKeyDown);
		victimPlayer.setSwimming(swimming);
		if (fallFlying && !victimPlayer.isFallFlying()) {
			victimPlayer.tryToStartFallFlying();
		} else if (!fallFlying && victimPlayer.isFallFlying()) {
			victimPlayer.stopFallFlying();
		}

		if (victimPlayer.connection != null) {
			victimPlayer.connection.resetPosition();
		}
		victimPlayer.resetLastActionTime();
		((ServerLevel) victimPlayer.level()).getChunkSource().move(victimPlayer);

		Vec3 movement = new Vec3(dx, dy, dz);
		victimPlayer.setOnGroundWithMovement(onGround, horizontalCollision, movement);
		victimPlayer.doCheckFallDamage(dx, dy, dz, onGround);
		if (dy > 0.0) {
			victimPlayer.resetFallDistance();
		}
		victimPlayer.checkMovementStatistics(dx, dy, dz);

		if (ServerPlayNetworking.canSend(victimPlayer, PossessedPosPayload.TYPE)) {
			int victimFlags = isInsideConfusionPortal(victimPlayer)
					? (stateFlags | ControllerMovePayload.FLAG_IN_PORTAL)
					: stateFlags;
			ServerPlayNetworking.send(victimPlayer, new PossessedPosPayload(
					payload.x(), payload.y(), payload.z(),
					payload.vx(), payload.vy(), payload.vz(),
					victimFlags
			));
		}
	}

	static void onControllerAttack(ServerPlayer controller, ControllerAttackPayload payload) {
		Session session = SESSIONS.get(controller.getUUID());
		if (session == null) {
			return;
		}
		MinecraftServer server = controller.level().getServer();
		if (server == null) {
			return;
		}
		Entity targetEntity = find(server, session.target);
		if (!(targetEntity instanceof ServerPlayer victimPlayer) || !victimPlayer.isAlive() || victimPlayer.isSpectator()) {
			return;
		}
		if (victimPlayer.isUsingItem()) {
			return;
		}

		ItemStack mainHand = victimPlayer.getMainHandItem();
		ServerLevel level = (ServerLevel) victimPlayer.level();
		if (!mainHand.isItemEnabled(level.enabledFeatures())
				|| victimPlayer.cannotAttackWithItem(mainHand, 5)
				|| mainHand.has(DataComponents.PIERCING_WEAPON)) {
			return;
		}

		victimPlayer.resetLastActionTime();
		if (payload.entityId() < 0) {
			victimPlayer.swing(InteractionHand.MAIN_HAND, true);
			victimPlayer.resetAttackStrengthTicker();
			return;
		}

		Entity attackTarget = level.getEntityOrPart(payload.entityId());
		if (attackTarget == null
				|| !attackTarget.isAlive()
				|| attackTarget.isSpectator()
				|| attackTarget == controller
				|| attackTarget == victimPlayer
				|| attackTarget instanceof Mannequin
				|| attackTarget instanceof ItemEntity
				|| attackTarget instanceof ExperienceOrb
				|| (attackTarget instanceof AbstractArrow arrow && !arrow.isAttackable())
				|| !level.getWorldBorder().isWithinBounds(attackTarget.blockPosition())) {
			return;
		}

		if (!victimPlayer.isWithinAttackRange(mainHand, attackTarget.getBoundingBox(), 3.0)) {
			return;
		}

		victimPlayer.attack(attackTarget);
		victimPlayer.swing(InteractionHand.MAIN_HAND, true);
		Drive.syncPlayerInventory(victimPlayer, controller, session);
	}

	private static Session findSessionByTarget(UUID targetUuid) {
		for (Session session : SESSIONS.values()) {
			if (session.target.equals(targetUuid)) {
				return session;
			}
		}
		return null;
	}

	private static void sendControllerResync(ServerPlayer controller, Session session, ServerPlayer victimPlayer, boolean teleport) {
		session.resyncSeq++;
		Vec3 vel = victimPlayer.getDeltaMovement();
		if (ServerPlayNetworking.canSend(controller, ControllerResyncPayload.TYPE)) {
			ServerPlayNetworking.send(controller, new ControllerResyncPayload(
					victimPlayer.getX(), victimPlayer.getY(), victimPlayer.getZ(),
					vel.x, vel.y, vel.z,
					teleport,
					session.resyncSeq
			));
		}
	}

	public static void onVictimTeleported(ServerPlayer victimPlayer) {
		Session session = findSessionByTarget(victimPlayer.getUUID());
		if (session == null) {
			return;
		}
		MinecraftServer server = victimPlayer.level().getServer();
		ServerPlayer controller = player(server, session.controller);
		if (controller != null) {
			sendControllerResync(controller, session, victimPlayer, true);
		}
		if (ServerPlayNetworking.canSend(victimPlayer, PossessedPosPayload.TYPE)) {
			Vec3 vel = victimPlayer.getDeltaMovement();
			int flags = encodeVictimFlags(victimPlayer);
			ServerPlayNetworking.send(victimPlayer, new PossessedPosPayload(
					victimPlayer.getX(), victimPlayer.getY(), victimPlayer.getZ(),
					(float) vel.x, (float) vel.y, (float) vel.z,
					flags
			));
		}
	}

	public static void onVictimMotion(ServerPlayer victimPlayer) {
		Session session = findSessionByTarget(victimPlayer.getUUID());
		if (session == null) {
			return;
		}
		MinecraftServer server = victimPlayer.level().getServer();
		if (server != null) {
			session.lastMotionSyncTick = server.getTickCount();
		}
		ServerPlayer controller = player(server, session.controller);
		if (controller != null) {
			sendControllerResync(controller, session, victimPlayer, false);
		}
	}

	public static void onVictimHurtMotion(ServerPlayer victimPlayer) {
		Session session = findSessionByTarget(victimPlayer.getUUID());
		if (session == null) {
			return;
		}
		MinecraftServer server = victimPlayer.level().getServer();
		if (server != null && session.lastMotionSyncTick == server.getTickCount()) {
			return;
		}
		onVictimMotion(victimPlayer);
	}

	private static boolean isInsideConfusionPortal(ServerPlayer player) {
		if (player.isOnPortalCooldown()) {
			return false;
		}
		return player.level().getBlockStates(player.getBoundingBox().deflate(1.0E-3))
				.anyMatch(state -> state.getBlock() instanceof Portal portal && portal.getLocalTransition() == Portal.Transition.CONFUSION);
	}

	private static int encodeVictimFlags(ServerPlayer victim) {
		int flags = 0;
		if (victim.onGround()) flags |= ControllerMovePayload.FLAG_ON_GROUND;
		if (victim.horizontalCollision) flags |= ControllerMovePayload.FLAG_HORIZONTAL_COLLISION;
		if (victim.isSprinting()) flags |= ControllerMovePayload.FLAG_SPRINTING;
		if (victim.isShiftKeyDown()) flags |= ControllerMovePayload.FLAG_SHIFT_KEY_DOWN;
		if (victim.isSwimming()) flags |= ControllerMovePayload.FLAG_SWIMMING;
		if (victim.isFallFlying()) flags |= ControllerMovePayload.FLAG_FALL_FLYING;
		if (isInsideConfusionPortal(victim)) flags |= ControllerMovePayload.FLAG_IN_PORTAL;
		return flags;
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
			} else if (find(server, session.target) instanceof LivingEntity targetEntity
					&& targetEntity.isAlive()
					&& !(targetEntity instanceof ServerPlayer targetServerPlayer && targetServerPlayer.wonGame)) {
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
					if (targetEntity instanceof ServerPlayer victimPlayer) {
						sendControllerResync(controllerPlayer, session, victimPlayer, true);
					}
					session.pendingCameraSync = false;
				}

				if (server.getTickCount() % 10 == 0) {
					controllerPlayer.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
				}

				ServerLevel targetLevel = (ServerLevel) targetEntity.level();
				if (targetEntity instanceof ServerPlayer victimPlayer) {
					pushVictim(victimPlayer, session);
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
						if (victimPlayer.connection != null) {
							victimPlayer.connection.send(new ClientboundSetHeldSlotPacket(controllerSlot));
						}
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

				if (session.useCd > 0) {
					session.useCd--;
				}

				if (targetEntity instanceof ServerPlayer victimPlayer) {
					Drive.tickPlayerAttack(targetLevel, victimPlayer, controllerPlayer, session);
				} else {
					if (session.attackCd > 0) {
						session.attackCd--;
					}
					if (session.attack() && session.attackCd <= 0) {
						Drive.attack(targetLevel, targetEntity, controllerPlayer, session);
						session.attackCd = 8;
					}
				}

				if (session.use()) {
					if (session.useCd <= 0) {
						Drive.use(targetLevel, targetEntity, controllerPlayer, session);
						session.useCd = targetEntity instanceof ServerPlayer ? 4 : 8;
					}
				} else if (targetEntity instanceof ServerPlayer victimPlayer && victimPlayer.isUsingItem()) {
					victimPlayer.releaseUsingItem();
				}
			} else {
				end(server, session.controller, controllerPlayer, "The target is no longer available: control ended.");
			}
		}
	}

	static void pushVictim(ServerPlayer victimPlayer, Session session) {
		victimPlayer.setYRot(session.yaw);
		victimPlayer.setXRot(session.pitch);
		victimPlayer.setYHeadRot(session.yaw);
		victimPlayer.setYBodyRot(session.yaw);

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
	}

	private static void openMenu(ServerPlayer player, OpenMenuPayload payload) {
		MinecraftServer server = player.level().getServer();

		if (player.entityTags().contains("impostor")) {
			Identifier functionId = Identifier.fromNamespaceAndPath("generic", "control_menu/open_menu");
			server.getFunctions().get(functionId).ifPresent(func -> {
				CommandSourceStack source = player.createCommandSourceStack()
						.withPermission(PermissionSet.ALL_PERMISSIONS)
						.withSuppressedOutput();
				server.getFunctions().execute(func, source);
			});
		}
	}
}
