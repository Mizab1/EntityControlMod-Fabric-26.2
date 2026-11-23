package me.mizab;

import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class Session {
    final UUID controller;
    final UUID target;
    final ResourceKey<Level> bodyDim;
    final double bodyX;
    final double bodyY;
    final double bodyZ;
    final float bodyYaw;
    final float bodyPitch;
    final String tag;
    boolean wasInvulnerable;
    boolean wasNoAi;
    float fwd;
    float strafe;
    float yaw;
    float pitch;
    int flags;
    int attackCd;
    int useCd;
    int dash;
    List<ItemStack> savedControllerInventory = null;
    int savedControllerSelectedSlot = 0;
    int lastControllerChangeCount = -1;
    int lastVictimChangeCount = -1;

    Session(UUID controller, UUID target, ResourceKey<Level> bodyDim, double bodyX, double bodyY, double bodyZ, float bodyYaw, float bodyPitch) {
        this.controller = controller;
        this.target = target;
        this.bodyDim = bodyDim;
        this.bodyX = bodyX;
        this.bodyY = bodyY;
        this.bodyZ = bodyZ;
        this.bodyYaw = bodyYaw;
        this.bodyPitch = bodyPitch;
        this.tag = "controlmod_body_" + controller;
    }

    boolean jump() {
        return (this.flags & 1) != 0;
    }

    boolean sneak() {
        return (this.flags & 2) != 0;
    }

    boolean sprint() {
        return (this.flags & 4) != 0;
    }

    boolean attack() {
        return (this.flags & 8) != 0;
    }

    boolean use() {
        return (this.flags & 16) != 0;
    }
}
