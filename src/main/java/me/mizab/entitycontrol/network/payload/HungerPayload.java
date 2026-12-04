package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record HungerPayload(int foodLevel, float saturation) implements CustomPacketPayload {
    public static final Type<HungerPayload> TYPE = new Type<>(EntityControl.id("hunger"));
    public static final StreamCodec<ByteBuf, HungerPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            HungerPayload::foodLevel,
            ByteBufCodecs.FLOAT,
            HungerPayload::saturation,
            HungerPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
