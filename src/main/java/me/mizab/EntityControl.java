package me.mizab;

import com.mojang.brigadier.CommandDispatcher;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class EntityControl implements ModInitializer {
	public static final String ID = "entity-control";
	static final Map<UUID, Session> SESSIONS = new HashMap<>();

	static Identifier id(String p) {
		return Identifier.fromNamespaceAndPath(ID, p);
	}

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(InputPayload.TYPE, InputPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StatePayload.TYPE, StatePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(InputPayload.TYPE, (p, ctx) -> onInput(ctx.player(), p));

		CommandRegistrationCallback.EVENT.register((d, reg, env) -> register(d));
		ServerTickEvents.END_SERVER_TICK.register(this::tick);
		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> end(server, handler.getPlayer().getUUID(), handler.getPlayer(), null)
		);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID u : new ArrayList<>(SESSIONS.keySet())) {
				end(server, u, null, null);
			}
		});
	}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(
				Commands.literal("control")
						.then(Commands.literal("stop").executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							if (!SESSIONS.containsKey(p.getUUID())) {
								c.getSource().sendFailure(Component.literal("You are not controlling anyone."));
								return 0;
							}
							end(c.getSource().getServer(), p.getUUID(), p, "Control ended.");
							return 1;
						}))
						.then(
								Commands.argument("target", EntityArgument.entity())
										.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
										.executes(c -> {
											ServerPlayer p = c.getSource().getPlayerOrException();
											Entity e = EntityArgument.getEntity(c, "target");
											String err = start(c.getSource().getServer(), p, e);
											if (err != null) {
												c.getSource().sendFailure(Component.literal(err));
												return 0;
											}
											return 1;
										})
						)
		);
	}

	static ServerPlayer player(MinecraftServer server, UUID u) {
		return server.getPlayerList().getPlayer(u);
	}

	static Entity find(MinecraftServer server, UUID u) {
		for (ServerLevel l : server.getAllLevels()) {
			Entity e = l.getEntity(u);
			if (e != null) {
				return e;
			}
		}
		return null;
	}

	static boolean isTarget(UUID u) {
		for (Session s : SESSIONS.values()) {
			if (s.target.equals(u)) {
				return true;
			}
		}
		return false;
	}

	static String start(MinecraftServer server, ServerPlayer p, Entity e) {
		if (SESSIONS.containsKey(p.getUUID())) {
			return "You are already controlling someone (/control stop to quit).";
		}

		if (!(e instanceof LivingEntity t)) {
			return "Invalid target (must be a player or a mob).";
		}

		if (t == p) {
			return "You cannot control yourself.";
		}

		if (t instanceof Mannequin || t instanceof ArmorStand || t instanceof EnderDragon) {
			return "This entity cannot be controlled.";
		}

		if (!t.isAlive()) {
			return "Target is dead.";
		}

		if (isTarget(t.getUUID()) || SESSIONS.containsKey(t.getUUID())) {
			return "This target is already being controlled.";
		}

		ServerLevel bodyLevel = p.level();
		Session s = new Session(
				p.getUUID(),
				t.getUUID(),
				bodyLevel.dimension(),
				p.getX(),
				p.getY(),
				p.getZ(),
				p.getYRot(),
				p.getXRot()
		);
		s.yaw = t.getYRot();
		s.pitch = t.getXRot();
		s.wasInvulnerable = p.isInvulnerable();

		if (t instanceof Mob m) {
			s.wasNoAi = m.isNoAi();
			m.setNoAi(true);
		}

		SESSIONS.put(p.getUUID(), s);
		spawnBody(server, bodyLevel, p, s);
		p.closeContainer();
		p.setInvulnerable(true);
		p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
		p.setCamera(t);
		ServerPlayNetworking.send(p, new StatePayload(t.getId(), !(t instanceof ServerPlayer)));

		if (t instanceof ServerPlayer v) {
			v.sendSystemMessage(Component.literal("Someone is taking control of your body..."));
		}

		return null;
	}

	static void spawnBody(MinecraftServer server, ServerLevel lvl, ServerPlayer p, Session s) {
		try {
			lvl.setChunkForced((int) Math.floor(s.bx) >> 4, (int) Math.floor(s.bz) >> 4, true);
			int[] a = UUIDUtil.uuidToIntArray(p.getUUID());
			String cmd = String.format(
					Locale.ROOT,
					"summon minecraft:mannequin %.3f %.3f %.3f {profile:{name:\"%s\",id:[I;%d,%d,%d,%d]},immovable:1b,Invulnerable:1b,hide_description:1b,Tags:[\"%s\"],Rotation:[%.1ff,0.0f]}",
					s.bx,
					s.by,
					s.bz,
					p.getName().getString(),
					a[0],
					a[1],
					a[2],
					a[3],
					s.tag,
					s.byaw
			);
			server.getCommands().performPrefixedCommand(
					server.createCommandSourceStack().withLevel(lvl).withSuppressedOutput(),
					cmd
			);
		} catch (Exception ignored) {
		}
	}

	static void removeBody(MinecraftServer server, Session s) {
		ServerLevel lvl = server.getLevel(s.bodyDim);
		if (lvl != null) {
			AABB box = new AABB(s.bx - 2.0, s.by - 2.0, s.bz - 2.0, s.bx + 2.0, s.by + 3.0, s.bz + 2.0);
			for (Mannequin m : lvl.getEntitiesOfClass(Mannequin.class, box, mx -> mx.entityTags().contains(s.tag))) {
				m.discard();
			}
			lvl.setChunkForced((int) Math.floor(s.bx) >> 4, (int) Math.floor(s.bz) >> 4, false);
		}
	}

	static void end(MinecraftServer server, UUID id, ServerPlayer known, String msg) {
		Session s = SESSIONS.remove(id);
		if (s != null) {
			ServerPlayer p = known != null ? known : player(server, id);
			Entity t = find(server, s.target);
			if (t instanceof Mob m) {
				m.setNoAi(s.wasNoAi);
			}

			if (t instanceof ServerPlayer v) {
				v.removeEffect(MobEffects.SLOWNESS);
				v.sendSystemMessage(Component.literal("You regain control of your body."));
			}

			removeBody(server, s);
			if (p != null) {
				p.closeContainer();
				p.removeEffect(MobEffects.INVISIBILITY);
				p.setInvulnerable(s.wasInvulnerable);
				ServerLevel bl = server.getLevel(s.bodyDim);
				if (bl != null) {
					p.teleportTo(bl, s.bx, s.by, s.bz, Set.of(), s.byaw, s.bpitch, true);
				}

				p.setCamera(null);
				if (p.connection != null) {
					ServerPlayNetworking.send(p, new StatePayload(-1, false));
				}

				if (msg != null) {
					p.sendSystemMessage(Component.literal(msg));
				}
			}
		}
	}

	static void onInput(ServerPlayer p, InputPayload in) {
		Session s = SESSIONS.get(p.getUUID());
		if (s != null
				&& Float.isFinite(in.fwd())
				&& Float.isFinite(in.strafe())
				&& Float.isFinite(in.yaw())
				&& Float.isFinite(in.pitch())) {
			s.fwd = Math.max(-1.0F, Math.min(1.0F, in.fwd()));
			s.strafe = Math.max(-1.0F, Math.min(1.0F, in.strafe()));
			s.yaw = in.yaw();
			s.pitch = Math.max(-90.0F, Math.min(90.0F, in.pitch()));
			s.flags = in.flags();

			MinecraftServer server = p.level().getServer();
			if ((in.flags() & 64) != 0) {
				end(server, p.getUUID(), p, "Control ended.");
			} else if ((in.flags() & 32) != 0 && find(server, s.target) instanceof LivingEntity le) {
				openInventory(p, le);
			}
		}
	}

	static void openInventory(ServerPlayer p, LivingEntity t) {
		Component title = Component.literal("Inventory of ").append(t.getName());
		if (t instanceof ServerPlayer v) {
			EquipContainer c = new EquipContainer(v, true);
			p.openMenu(new SimpleMenuProvider((cid, inv, pl) -> new ChestMenu(MenuType.GENERIC_9x1, cid, v.getInventory(), c, 1), title));
		} else {
			EquipContainer c = new EquipContainer(t, false);
			p.openMenu(new SimpleMenuProvider((cid, inv, pl) -> new ChestMenu(MenuType.GENERIC_9x1, cid, inv, c, 1), title));
		}
	}

	void tick(MinecraftServer server) {
		for (Session s : new ArrayList<>(SESSIONS.values())) {
			ServerPlayer p = player(server, s.controller);
			if (p == null) {
				end(server, s.controller, null, null);
			} else if (find(server, s.target) instanceof LivingEntity t && t.isAlive()) {
				if (p.getCamera() != t) {
					p.setCamera(t);
				}

				if (server.getTickCount() % 10 == 0) {
					p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
					if (t instanceof ServerPlayer v) {
						v.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 0, false, false, false));
					}
				}

				ServerLevel lvl = (ServerLevel) t.level();
				if (t instanceof ServerPlayer v) {
					pushVictim(v, s);
				} else {
					Drive.drive(lvl, t, s);
				}

				if (s.attackCd > 0) {
					s.attackCd--;
				}

				if (s.useCd > 0) {
					s.useCd--;
				}

				if (s.attack() && s.attackCd <= 0) {
					Drive.attack(lvl, t, p);
					s.attackCd = 12;
				}

				if (s.use() && s.useCd <= 0) {
					Drive.use(lvl, t, p, s);
					s.useCd = 15;
				}
			} else {
				end(server, s.controller, p, "The target is no longer available: control ended.");
			}
		}
	}

	static void pushVictim(ServerPlayer v, Session s) {
		if (s.fwd != 0.0F || s.strafe != 0.0F || s.jump()) {
			double yaw = Math.toRadians(v.getYRot());
			double sin = Math.sin(yaw);
			double cos = Math.cos(yaw);
			double mx = -sin * s.fwd + cos * s.strafe;
			double mz = cos * s.fwd + sin * s.strafe;
			double len = Math.sqrt(mx * mx + mz * mz);
			if (len > 1.0) {
				mx /= len;
				mz /= len;
			}

			Vec3 dm = v.getDeltaMovement();
			double ny = s.jump() && v.onGround() ? 0.42 : dm.y;
			v.setDeltaMovement(dm.x + mx * 0.06, ny, dm.z + mz * 0.06);
			v.connection.send(new ClientboundSetEntityMotionPacket(v));
		}
	}
}