package me.mizab.entitycontrol;

import java.util.*;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class Session {
    public final UUID controller;
    public final UUID target;
    public final ResourceKey<Level> bodyDim;
    public final double bodyX;
    public final double bodyY;
    public final double bodyZ;
    public final float bodyYaw;
    public final float bodyPitch;
    public final String tag;
    public boolean wasInvulnerable;
    public boolean wasNoAi;
    public float fwd;
    public float strafe;
    public float yaw;
    public float pitch;
    public int flags;
    public int attackCd;
    public int useCd;
    public int dash;
    public List<ItemStack> savedControllerInventory = null;
    public int savedControllerSelectedSlot = 0;
    public int lastControllerChangeCount = -1;
    public int lastVictimChangeCount = -1;
    public int lastVictimFoodLevel = -1;
    public float lastVictimSaturation = -1.0f;
    public float lastSentVictimYaw = Float.NaN;
    public float lastSentVictimPitch = Float.NaN;
    public float lastSentVictimFwd = Float.NaN;
    public float lastSentVictimStrafe = Float.NaN;
    public int lastSentVictimInputFlags = -1;
    public int lastVictimSelectedSlot = -1;
    public boolean pendingCameraSync = false;
    public int resyncSeq = 0;
    public int lastMotionSyncTick = -1;
    public BlockPos breakingPos = null;
    public float breakingProgress = 0.0F;
    public int breakCd = 0;
    public int miningSwingCd = 0;
    public Collection<MobEffectInstance> appliedEffects = new ArrayList<>();

    public Session(UUID controller, UUID target, ResourceKey<Level> bodyDim, double bodyX, double bodyY, double bodyZ, float bodyYaw, float bodyPitch) {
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
