package me.mizab;

import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

final class EquipContainer implements Container {
    static final EquipmentSlot[] PLAYER = new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
    };
    static final EquipmentSlot[] MOB = new EquipmentSlot[]{
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    final LivingEntity e;
    final EquipmentSlot[] slots;

    EquipContainer(LivingEntity e, boolean isPlayer) {
        this.e = e;
        this.slots = isPlayer ? PLAYER : MOB;
    }

    private EquipmentSlot slot(int i) {
        return i >= 0 && i < this.slots.length ? this.slots[i] : null;
    }

    @Override
    public int getContainerSize() {
        return 9;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < this.slots.length; i++) {
            if (!this.getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int i) {
        EquipmentSlot s = this.slot(i);
        return s == null ? ItemStack.EMPTY : this.e.getItemBySlot(s);
    }

    @Override
    public ItemStack removeItem(int i, int count) {
        EquipmentSlot s = this.slot(i);
        if (s == null) {
            return ItemStack.EMPTY;
        }

        ItemStack cur = this.e.getItemBySlot(s);
        if (cur.isEmpty()) {
            return ItemStack.EMPTY;
        }

        ItemStack out = cur.split(count);
        this.e.setItemSlot(s, cur.isEmpty() ? ItemStack.EMPTY : cur);
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int i) {
        EquipmentSlot s = this.slot(i);
        if (s == null) {
            return ItemStack.EMPTY;
        }

        ItemStack cur = this.e.getItemBySlot(s);
        this.e.setItemSlot(s, ItemStack.EMPTY);
        return cur;
    }

    @Override
    public void setItem(int i, ItemStack stack) {
        EquipmentSlot s = this.slot(i);
        if (s != null) {
            this.e.setItemSlot(s, stack);
        }
    }

    @Override
    public void setChanged() {
    }

    @Override
    public boolean stillValid(Player p) {
        return this.e.isAlive() && !this.e.isRemoved();
    }

    @Override
    public boolean canPlaceItem(int i, ItemStack stack) {
        return this.slot(i) != null;
    }

    @Override
    public void clearContent() {
        for (EquipmentSlot s : this.slots) {
            this.e.setItemSlot(s, ItemStack.EMPTY);
        }
    }
}