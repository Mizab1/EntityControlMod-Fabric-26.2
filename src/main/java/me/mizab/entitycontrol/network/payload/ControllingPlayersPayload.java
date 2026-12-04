package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ControllingPlayersPayload(List<UUID> controllerUuids, List<UUID> targetUuids) implements CustomPacketPayload {
    public static final Type<ControllingPlayersPayload> TYPE = new Type<>(EntityControl.id("controlling_players"));
    public static final StreamCodec<ByteBuf, ControllingPlayersPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ControllingPlayersPayload::controllerUuids,
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ControllingPlayersPayload::targetUuids,
            ControllingPlayersPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
