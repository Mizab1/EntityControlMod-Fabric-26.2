package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C resync sent to the controller when the server forces a teleport, position correction, or knockback impulse.
 */
public record ControllerResyncPayload(
        double x,
        double y,
        double z,
        double vx,
        double vy,
        double vz,
        boolean teleport,
        int resyncSeq
) implements CustomPacketPayload {
    public static final Type<ControllerResyncPayload> TYPE = new Type<>(EntityControl.id("controller_resync"));
    public static final StreamCodec<ByteBuf, ControllerResyncPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeDouble(payload.x);
                buf.writeDouble(payload.y);
                buf.writeDouble(payload.z);
                buf.writeDouble(payload.vx);
                buf.writeDouble(payload.vy);
                buf.writeDouble(payload.vz);
                buf.writeBoolean(payload.teleport);
                buf.writeInt(payload.resyncSeq);
            },
            buf -> new ControllerResyncPayload(
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readBoolean(),
                    buf.readInt()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
