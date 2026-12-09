package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S real-time attack or air-swing dispatched immediately when the controller left-clicks while possessing a player.
 */
public record ControllerAttackPayload(int entityId) implements CustomPacketPayload {
    public static final Type<ControllerAttackPayload> TYPE = new Type<>(EntityControl.id("controller_attack"));
    public static final StreamCodec<ByteBuf, ControllerAttackPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            ControllerAttackPayload::entityId,
            ControllerAttackPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
