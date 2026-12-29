package ru.theworld.network;

import java.util.UUID;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import ru.theworld.TheWorld;

public class PacketState implements IMessage {
    public boolean active;
    public UUID stopper;
    public boolean announce;
    public int duration;

    public PacketState() {
    }

    public PacketState(boolean active, UUID stopper, boolean announce, int duration) {
        this.active = active;
        this.stopper = stopper;
        this.announce = announce;
        this.duration = duration;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        active = buf.readBoolean();
        long most = buf.readLong();
        long least = buf.readLong();
        stopper = active ? new UUID(most, least) : null;
        announce = buf.readBoolean();
        duration = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(active);
        buf.writeLong(stopper == null ? 0L : stopper.getMostSignificantBits());
        buf.writeLong(stopper == null ? 0L : stopper.getLeastSignificantBits());
        buf.writeBoolean(announce);
        buf.writeInt(duration);
    }

    public static class Handler implements IMessageHandler<PacketState, IMessage> {
        @Override
        public IMessage onMessage(PacketState message, MessageContext context) {
            TheWorld.proxy.handleState(message);
            return null;
        }
    }
}
