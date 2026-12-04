package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record InputPayload(float fwd, float strafe, float yaw, float pitch, int flags) implements CustomPacketPayload {
    public static final Type<InputPayload> TYPE = new Type<>(EntityControl.id("input"));
    public static final StreamCodec<ByteBuf, InputPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT,
            InputPayload::fwd,
            ByteBufCodecs.FLOAT,
            InputPayload::strafe,
            ByteBufCodecs.FLOAT,
            InputPayload::yaw,
            ByteBufCodecs.FLOAT,
            InputPayload::pitch,
            ByteBufCodecs.VAR_INT,
            InputPayload::flags,
            InputPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}