package me.mizab.session;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import me.mizab.inventory.InventorySync;
import me.mizab.network.payload.HungerPayload;
import me.mizab.network.payload.InputPayload;
import me.mizab.network.payload.PossessedLookPayload;
import me.mizab.network.payload.PossessedPayload;
import me.mizab.network.payload.StatePayload;
import me.mizab.puppet.MannequinManager;
import me.mizab.puppet.PuppetController;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.phys.Vec3;

public final class SessionManager {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private SessionManager() {
    }

    public static Map<UUID, Session> getSessions() {
        return SESSIONS;
    }

    public static Session getSession(UUID controllerUuid) {
        return SESSIONS.get(controllerUuid);
    }

    public static boolean isControlling(UUID playerUuid) {
        return SESSIONS.containsKey(playerUuid);
    }

    public static boolean isTarget(UUID entityUuid) {
        for (Session session : SESSIONS.values()) {
            if (session.target.equals(entityUuid)) {
                return true;
            }
        }
        return false;
    }

    public static ServerPlayer player(MinecraftServer server, UUID playerUuid) {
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

    public static String start(MinecraftServer server, ServerPlayer player, Entity targetEntity) {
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
        MannequinManager.spawnBody(server, bodyLevel, player, session);
        player.closeContainer();
        player.setInvulnerable(true);
        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
        MannequinManager.sendEmptyEquipment(player);
        player.setCamera(livingTarget);
        ServerPlayNetworking.send(player, new StatePayload(livingTarget.getId(), true));

        if (livingTarget instanceof ServerPlayer targetPlayer) {
            session.savedControllerInventory = InventorySync.saveInventory(player.getInventory());
            session.savedControllerSelectedSlot = player.getInventory().getSelectedSlot();
            InventorySync.copyInventory(targetPlayer.getInventory(), player.getInventory());
            player.inventoryMenu.broadcastChanges();
            session.lastControllerChangeCount = player.getInventory().getTimesChanged();
            session.lastVictimChangeCount = targetPlayer.getInventory().getTimesChanged();
            FoodData food = targetPlayer.getFoodData();
            ServerPlayNetworking.send(player, new HungerPayload(food.getFoodLevel(), food.getSaturationLevel()));
            session.lastVictimFoodLevel = food.getFoodLevel();
            session.lastVictimSaturation = food.getSaturationLevel();
            ServerPlayNetworking.send(targetPlayer, new PossessedPayload(true));
            ServerPlayNetworking.send(targetPlayer, new PossessedLookPayload(session.yaw, session.pitch));
            session.lastSentVictimYaw = session.yaw;
            session.lastSentVictimPitch = session.pitch;
            targetPlayer.getInventory().setSelectedSlot(session.savedControllerSelectedSlot);
            targetPlayer.connection.send(new ClientboundSetHeldSlotPacket(session.savedControllerSelectedSlot));
            targetPlayer.inventoryMenu.broadcastChanges();
            session.lastVictimSelectedSlot = session.savedControllerSelectedSlot;
            targetPlayer.sendSystemMessage(Component.literal("Someone is taking control of your body..."));
        }

        return null;
    }

    public static void end(MinecraftServer server, UUID controllerUuid, ServerPlayer knownPlayer, String message) {
        Session session = SESSIONS.remove(controllerUuid);
        if (session != null) {
            ServerPlayer player = knownPlayer != null ? knownPlayer : player(server, controllerUuid);
            Entity targetEntity = find(server, session.target);
            if (targetEntity instanceof Mob mobTarget) {
                mobTarget.setNoAi(session.wasNoAi);
            }

            if (targetEntity instanceof ServerPlayer victimPlayer) {
                victimPlayer.removeEffect(MobEffects.SLOWNESS);
                ServerPlayNetworking.send(victimPlayer, new PossessedPayload(false));
                victimPlayer.sendSystemMessage(Component.literal("You regain control of your body."));
            }

            if (session.savedControllerInventory != null) {
                if (targetEntity instanceof ServerPlayer victimPlayer && player != null) {
                    InventorySync.copyInventory(player.getInventory(), victimPlayer.getInventory());
                    victimPlayer.inventoryMenu.broadcastChanges();
                }
                if (player != null) {
                    InventorySync.restoreInventory(session.savedControllerInventory, session.savedControllerSelectedSlot, player.getInventory());
                    player.inventoryMenu.broadcastChanges();
                }
                session.savedControllerInventory = null;
            }

            MannequinManager.removeBody(server, session);
            if (player != null) {
                player.closeContainer();
                player.removeEffect(MobEffects.INVISIBILITY);
                MannequinManager.sendRealEquipment(player);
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

    public static void onInput(ServerPlayer player, InputPayload input) {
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
            }

            if ((input.flags() & 64) != 0) {
                end(server, player.getUUID(), player, "Control ended.");
            } else if ((input.flags() & 32) != 0 && find(server, session.target) instanceof LivingEntity livingEntity) {
                InventorySync.openEquipmentMenu(player, livingEntity);
            }
        }
    }

    public static void tick(MinecraftServer server) {
        for (Session session : new ArrayList<>(SESSIONS.values())) {
            ServerPlayer controllerPlayer = player(server, session.controller);
            if (controllerPlayer == null) {
                end(server, session.controller, null, null);
            } else if (find(server, session.target) instanceof LivingEntity targetEntity && targetEntity.isAlive()) {
                if (controllerPlayer.getCamera() != targetEntity) {
                    controllerPlayer.setCamera(targetEntity);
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
                        victimPlayer.connection.send(new ClientboundSetHeldSlotPacket(controllerSlot));
                        session.lastVictimSelectedSlot = controllerSlot;
                    }

                    int victimChanges = victimPlayer.getInventory().getTimesChanged();
                    int controllerChanges = controllerPlayer.getInventory().getTimesChanged();
                    if (victimChanges != session.lastVictimChangeCount) {
                        InventorySync.copyInventory(victimPlayer.getInventory(), controllerPlayer.getInventory());
                        controllerPlayer.inventoryMenu.broadcastChanges();
                        session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
                        session.lastControllerChangeCount = controllerPlayer.getInventory().getTimesChanged();
                    } else if (controllerChanges != session.lastControllerChangeCount) {
                        InventorySync.copyInventory(controllerPlayer.getInventory(), victimPlayer.getInventory());
                        victimPlayer.inventoryMenu.broadcastChanges();
                        session.lastControllerChangeCount = controllerPlayer.getInventory().getTimesChanged();
                        session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
                    } else if (!InventorySync.inventoriesEqual(controllerPlayer.getInventory(), victimPlayer.getInventory())) {
                        InventorySync.copyInventory(victimPlayer.getInventory(), controllerPlayer.getInventory());
                        controllerPlayer.inventoryMenu.broadcastChanges();
                        session.lastVictimChangeCount = victimPlayer.getInventory().getTimesChanged();
                        session.lastControllerChangeCount = controllerPlayer.getInventory().getTimesChanged();
                    }
                } else {
                    PuppetController.drive(targetLevel, targetEntity, session);
                }

                if (session.attackCd > 0) {
                    session.attackCd--;
                }

                if (session.useCd > 0) {
                    session.useCd--;
                }

                if (session.attack() && session.attackCd <= 0) {
                    PuppetController.attack(targetLevel, targetEntity, controllerPlayer, session);
                    session.attackCd = 8;
                }

                if (session.use() && session.useCd <= 0) {
                    PuppetController.use(targetLevel, targetEntity, controllerPlayer, session);
                    session.useCd = 8;
                }
            } else {
                end(server, session.controller, controllerPlayer, "The target is no longer available: control ended.");
            }
        }
    }

    private static void pushVictim(ServerPlayer victimPlayer, Session session) {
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

        if (session.fwd != 0.0F || session.strafe != 0.0F || session.jump()) {
            double yaw = Math.toRadians(session.yaw);
            double sin = Math.sin(yaw);
            double cos = Math.cos(yaw);
            double motionX = -sin * session.fwd + cos * session.strafe;
            double motionZ = cos * session.fwd + sin * session.strafe;
            double length = Math.sqrt(motionX * motionX + motionZ * motionZ);
            if (length > 1.0) {
                motionX /= length;
                motionZ /= length;
            }

            double impulse = 0.08;
            if (session.sprint()) {
                impulse *= 1.4;
            } else if (session.sneak()) {
                impulse *= 0.35;
            }

            Vec3 deltaMovement = victimPlayer.getDeltaMovement();
            double newDeltaY = session.jump() && victimPlayer.onGround() ? 0.42 : deltaMovement.y;
            victimPlayer.setDeltaMovement(deltaMovement.x + motionX * impulse, newDeltaY, deltaMovement.z + motionZ * impulse);
            victimPlayer.connection.send(new ClientboundSetEntityMotionPacket(victimPlayer));
        }
    }
}
