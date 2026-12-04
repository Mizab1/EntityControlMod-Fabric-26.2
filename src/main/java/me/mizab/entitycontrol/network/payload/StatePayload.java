package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record StatePayload(int targetId, boolean rotatable) implements CustomPacketPayload {
    public static final Type<StatePayload> TYPE = new Type<>(EntityControl.id("state"));
    public static final StreamCodec<ByteBuf, StatePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.INT,
            StatePayload::targetId,
            ByteBufCodecs.BOOL,
            StatePayload::rotatable,
            StatePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}