package me.mizab.inventory;

import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class EquipContainer implements Container {
    static final EquipmentSlot[] PLAYER = new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
    };
    static final EquipmentSlot[] MOB = new EquipmentSlot[]{
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    final LivingEntity entity;
    final EquipmentSlot[] slots;

    public EquipContainer(LivingEntity entity, boolean isPlayer) {
        this.entity = entity;
        this.slots = isPlayer ? PLAYER : MOB;
    }

    private EquipmentSlot slot(int slotIndex) {
        return slotIndex >= 0 && slotIndex < this.slots.length ? this.slots[slotIndex] : null;
    }

    @Override
    public int getContainerSize() {
        return 9;
    }

    @Override
    public boolean isEmpty() {
        for (int slotIndex = 0; slotIndex < this.slots.length; slotIndex++) {
            if (!this.getItem(slotIndex).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slotIndex) {
        EquipmentSlot slot = this.slot(slotIndex);
        return slot == null ? ItemStack.EMPTY : this.entity.getItemBySlot(slot);
    }

    @Override
    public ItemStack removeItem(int slotIndex, int count) {
        EquipmentSlot slot = this.slot(slotIndex);
        if (slot == null) {
            return ItemStack.EMPTY;
        }

        ItemStack currentStack = this.entity.getItemBySlot(slot);
        if (currentStack.isEmpty()) {
            return ItemStack.EMPTY;
        }

        ItemStack splitStack = currentStack.split(count);
        this.entity.setItemSlot(slot, currentStack.isEmpty() ? ItemStack.EMPTY : currentStack);
        return splitStack;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slotIndex) {
        EquipmentSlot slot = this.slot(slotIndex);
        if (slot == null) {
            return ItemStack.EMPTY;
        }

        ItemStack currentStack = this.entity.getItemBySlot(slot);
        this.entity.setItemSlot(slot, ItemStack.EMPTY);
        return currentStack;
    }

    @Override
    public void setItem(int slotIndex, ItemStack stack) {
        EquipmentSlot slot = this.slot(slotIndex);
        if (slot != null) {
            this.entity.setItemSlot(slot, stack);
        }
    }

    @Override
    public void setChanged() {
    }

    @Override
    public boolean stillValid(Player player) {
        return this.entity.isAlive() && !this.entity.isRemoved();
    }

    @Override
    public boolean canPlaceItem(int slotIndex, ItemStack stack) {
        return this.slot(slotIndex) != null;
    }

    @Override
    public void clearContent() {
        for (EquipmentSlot slot : this.slots) {
            this.entity.setItemSlot(slot, ItemStack.EMPTY);
        }
    }
}
