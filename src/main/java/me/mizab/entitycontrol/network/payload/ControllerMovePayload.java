package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S movement state sent by the controller client while simulating a possessed player.
 */
public record ControllerMovePayload(
        double x,
        double y,
        double z,
        float vx,
        float vy,
        float vz,
        float yaw,
        float pitch,
        int stateFlags,
        int resyncSeq
) implements CustomPacketPayload {
    public static final int FLAG_ON_GROUND = 1;
    public static final int FLAG_HORIZONTAL_COLLISION = 2;
    public static final int FLAG_SPRINTING = 4;
    public static final int FLAG_SHIFT_KEY_DOWN = 8;
    public static final int FLAG_SWIMMING = 16;
    public static final int FLAG_FALL_FLYING = 32;
    public static final int FLAG_IN_PORTAL = 64;

    public static final Type<ControllerMovePayload> TYPE = new Type<>(EntityControl.id("controller_move"));
    public static final StreamCodec<ByteBuf, ControllerMovePayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeDouble(payload.x);
                buf.writeDouble(payload.y);
                buf.writeDouble(payload.z);
                buf.writeFloat(payload.vx);
                buf.writeFloat(payload.vy);
                buf.writeFloat(payload.vz);
                buf.writeFloat(payload.yaw);
                buf.writeFloat(payload.pitch);
                buf.writeInt(payload.stateFlags);
                buf.writeInt(payload.resyncSeq);
            },
            buf -> new ControllerMovePayload(
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readInt(),
                    buf.readInt()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
