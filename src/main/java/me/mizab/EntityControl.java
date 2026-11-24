package me.mizab;

import java.util.ArrayList;
import java.util.UUID;
import me.mizab.command.ControlCommand;
import me.mizab.inventory.InventorySync;
import me.mizab.network.payload.HungerPayload;
import me.mizab.network.payload.InputPayload;
import me.mizab.network.payload.PossessedLookPayload;
import me.mizab.network.payload.PossessedPayload;
import me.mizab.network.payload.StatePayload;
import me.mizab.puppet.MannequinManager;
import me.mizab.session.Session;
import me.mizab.session.SessionManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;

public class EntityControl implements ModInitializer {
    public static final String ID = "entity-control";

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

        ServerPlayNetworking.registerGlobalReceiver(InputPayload.TYPE, (payload, context) -> SessionManager.onInput(context.player(), payload));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> ControlCommand.register(dispatcher));
        ServerTickEvents.END_SERVER_TICK.register(SessionManager::tick);
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> SessionManager.end(server, handler.getPlayer().getUUID(), handler.getPlayer(), null)
        );
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (UUID controllerUuid : new ArrayList<>(SessionManager.getSessions().keySet())) {
                SessionManager.end(server, controllerUuid, null, null);
            }
        });
    }

    // Convenience delegates for backwards compatibility
    public static boolean isControlling(UUID playerUuid) {
        return SessionManager.isControlling(playerUuid);
    }

    public static boolean isTarget(UUID entityUuid) {
        return SessionManager.isTarget(entityUuid);
    }

    public static Session getSession(UUID controllerUuid) {
        return SessionManager.getSession(controllerUuid);
    }

    public static Entity find(MinecraftServer server, UUID entityUuid) {
        return SessionManager.find(server, entityUuid);
    }

    public static void copyInventory(Inventory from, Inventory to) {
        InventorySync.copyInventory(from, to);
    }

    public static void syncVictimPickup(ServerPlayer victimPlayer) {
        InventorySync.syncVictimPickup(victimPlayer);
    }

    public static void sendEmptyEquipment(ServerPlayer player) {
        MannequinManager.sendEmptyEquipment(player);
    }

    public static void sendRealEquipment(ServerPlayer player) {
        MannequinManager.sendRealEquipment(player);
    }
}
