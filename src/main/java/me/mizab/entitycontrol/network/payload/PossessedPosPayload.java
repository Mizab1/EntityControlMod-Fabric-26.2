package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C position and movement-flag update sent directly to the possessed victim's client.
 */
public record PossessedPosPayload(
        double x,
        double y,
        double z,
        float vx,
        float vy,
        float vz,
        int stateFlags
) implements CustomPacketPayload {
    public static final Type<PossessedPosPayload> TYPE = new Type<>(EntityControl.id("possessed_pos"));
    public static final StreamCodec<ByteBuf, PossessedPosPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeDouble(payload.x);
                buf.writeDouble(payload.y);
                buf.writeDouble(payload.z);
                buf.writeFloat(payload.vx);
                buf.writeFloat(payload.vy);
                buf.writeFloat(payload.vz);
                buf.writeInt(payload.stateFlags);
            },
            buf -> new PossessedPosPayload(
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readInt()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
