package ru.prikol;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Состояние таймера, которое сервер шлёт клиентам. event = -1 во время паузы. */
public record Hud(boolean on, int event, int left, int next, String first, String second) implements CustomPacketPayload {
    public static final Type<Hud> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("prikol", "hud"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Hud> CODEC = StreamCodec.of(
        (buf, h) -> {
            buf.writeBoolean(h.on); buf.writeInt(h.event); buf.writeInt(h.left);
            buf.writeInt(h.next); buf.writeUtf(h.first); buf.writeUtf(h.second);
        },
        buf -> new Hud(buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readUtf(), buf.readUtf()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
