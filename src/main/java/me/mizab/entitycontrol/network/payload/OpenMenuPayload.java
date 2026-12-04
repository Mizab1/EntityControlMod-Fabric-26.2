package me.mizab.entitycontrol.network.payload;

import me.mizab.entitycontrol.EntityControl;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenMenuPayload() implements CustomPacketPayload {
    public static final OpenMenuPayload INSTANCE = new OpenMenuPayload();

    public static final CustomPacketPayload.Type<OpenMenuPayload> TYPE =
            new CustomPacketPayload.Type<>(EntityControl.id("open_menu"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenMenuPayload> CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
