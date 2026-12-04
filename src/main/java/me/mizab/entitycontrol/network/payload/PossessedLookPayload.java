package me.mizab.entitycontrol.network.payload;

import io.netty.buffer.ByteBuf;
import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PossessedLookPayload(float yaw, float pitch) implements CustomPacketPayload {
	public static final Type<PossessedLookPayload> TYPE = new Type<>(EntityControl.id("possessed_look"));
	public static final StreamCodec<ByteBuf, PossessedLookPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT,
			PossessedLookPayload::yaw,
			ByteBufCodecs.FLOAT,
			PossessedLookPayload::pitch,
			PossessedLookPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
