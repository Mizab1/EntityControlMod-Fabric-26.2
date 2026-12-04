package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PossessedInputPayload(float fwd, float strafe, int flags) implements CustomPacketPayload {
    public static final Type<PossessedInputPayload> TYPE = new Type<>(EntityControl.id("possessed_input"));
    public static final StreamCodec<ByteBuf, PossessedInputPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT,
            PossessedInputPayload::fwd,
            ByteBufCodecs.FLOAT,
            PossessedInputPayload::strafe,
            ByteBufCodecs.VAR_INT,
            PossessedInputPayload::flags,
            PossessedInputPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
