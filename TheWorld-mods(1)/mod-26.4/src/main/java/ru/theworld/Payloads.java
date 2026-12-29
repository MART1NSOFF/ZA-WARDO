package ru.theworld;

import java.util.UUID;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class Payloads {
    private Payloads() {
    }

    /** Клиент -> сервер: нажата клавиша остановки. */
    public record Toggle() implements CustomPacketPayload {
        public static final Toggle INSTANCE = new Toggle();
        public static final CustomPacketPayload.Type<Toggle> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TheWorld.ID, "toggle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public CustomPacketPayload.Type<Toggle> type() {
            return TYPE;
        }
    }

    /** Сервер -> клиент: остановлено ли время и кем. */
    public record State(boolean active, UUID stopper) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<State> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TheWorld.ID, "state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buf, state) -> {
                    buf.writeBoolean(state.active());
                    buf.writeLong(state.stopper().getMostSignificantBits());
                    buf.writeLong(state.stopper().getLeastSignificantBits());
                },
                buf -> {
                    boolean active = buf.readBoolean();
                    long most = buf.readLong();
                    long least = buf.readLong();
                    return new State(active, new UUID(most, least));
                });

        @Override
        public CustomPacketPayload.Type<State> type() {
            return TYPE;
        }
    }
}
