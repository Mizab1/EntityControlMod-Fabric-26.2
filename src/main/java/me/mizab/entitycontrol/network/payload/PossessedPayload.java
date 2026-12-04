package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PossessedPayload(boolean possessed) implements CustomPacketPayload {
    public static final Type<PossessedPayload> TYPE = new Type<>(EntityControl.id("possessed"));
    public static final StreamCodec<ByteBuf, PossessedPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            PossessedPayload::possessed,
            PossessedPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
