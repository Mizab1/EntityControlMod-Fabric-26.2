package me.mizab;

import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

final class Session {
    final UUID controller;
    final UUID target;
    final ResourceKey<Level> bodyDim;
    final double bx;
    final double by;
    final double bz;
    final float byaw;
    final float bpitch;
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

    Session(UUID controller, UUID target, ResourceKey<Level> dim, double bx, double by, double bz, float byaw, float bpitch) {
        this.controller = controller;
        this.target = target;
        this.bodyDim = dim;
        this.bx = bx;
        this.by = by;
        this.bz = bz;
        this.byaw = byaw;
        this.bpitch = bpitch;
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