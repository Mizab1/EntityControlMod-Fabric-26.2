package me.mizab.entitycontrol.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.util.Set;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Shadow private int aboveGroundTickCount;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Shadow private int awaitingTeleport;

    @Shadow
    public abstract void resetPosition();

    @Inject(
            method = "handleMovePlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void entityControl$ignoreVictimMovePackets(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (EntityControl.isTarget(this.player.getUUID())) {
            ci.cancel();
        }
    }

    @Inject(method = "tickPlayer", at = @At("HEAD"))
    private void entityControl$syncVictimConnectionState(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControl.isTarget(this.player.getUUID())) {
            this.resetPosition();
            this.clientIsFloating = false;
            this.aboveGroundTickCount = 0;
        }
    }

    @WrapWithCondition(
            method = "tickPlayer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;absSnapTo(DDDFF)V")
    )
    private boolean entityControl$skipVictimGoodPosSnap(ServerPlayer instance, double x, double y, double z, float yaw, float pitch) {
        return !EntityControl.isTarget(instance.getUUID());
    }

    @Inject(
            method = "handleAcceptTeleportPacket",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void entityControl$acceptVictimTeleport(ServerboundAcceptTeleportationPacket packet, CallbackInfo ci) {
        if (EntityControl.isTarget(this.player.getUUID())) {
            if (packet.getId() == this.awaitingTeleport) {
                this.player.hasChangedDimension();
                this.awaitingPositionFromClient = null;
                this.resetPosition();
            }
            ci.cancel();
        }
    }

    @Inject(
            method = "teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V",
            at = @At("TAIL")
    )
    private void entityControl$resyncControllerOnTeleport(PositionMoveRotation posMoveRot, Set<Relative> relatives, CallbackInfo ci) {
        if (EntityControl.isTarget(this.player.getUUID())) {
            this.resetPosition();
            EntityControl.onVictimTeleported(this.player);
        }
    }
}
