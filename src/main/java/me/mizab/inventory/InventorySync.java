package me.mizab.inventory;

import java.util.ArrayList;
import java.util.List;
import me.mizab.session.Session;
import me.mizab.session.SessionManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

public final class InventorySync {
    private InventorySync() {
    }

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

    public static void syncVictimPickup(ServerPlayer victimPlayer) {
        for (Session session : SessionManager.getSessions().values()) {
            if (session.target.equals(victimPlayer.getUUID())) {
                ServerPlayer controller = SessionManager.player(victimPlayer.level().getServer(), session.controller);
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

    public static void openEquipmentMenu(ServerPlayer player, LivingEntity targetEntity) {
        if (targetEntity instanceof ServerPlayer) {
            return;
        }
        Component title = Component.literal("Equipment of ").append(targetEntity.getName());
        EquipContainer equipContainer = new EquipContainer(targetEntity, false);
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, playerEntity) -> new ChestMenu(MenuType.GENERIC_9x1, containerId, playerInventory, equipContainer, 1),
                title
        ));
    }
}
