package me.mizab.puppet;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import me.mizab.session.Session;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public final class MannequinManager {
    private MannequinManager() {
    }

    public static void spawnBody(MinecraftServer server, ServerLevel level, ServerPlayer player, Session session) {
        try {
            level.setChunkForced((int) Math.floor(session.bodyX) >> 4, (int) Math.floor(session.bodyZ) >> 4, true);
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
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
        } catch (Exception ignored) {
        }
    }

    public static void removeBody(MinecraftServer server, Session session) {
        try {
            ServerLevel level = server.getLevel(session.bodyDim);
            if (level != null) {
                level.setChunkForced((int) Math.floor(session.bodyX) >> 4, (int) Math.floor(session.bodyZ) >> 4, false);
            }
            String command = String.format(Locale.ROOT, "kill @e[type=minecraft:mannequin,tag=%s]", session.tag);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
        } catch (Exception ignored) {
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
}
