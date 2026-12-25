package com.seasonalchanges.avalanche;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server to client: how much noise this player is making, to be shown to them. */
public class NoiseMessage implements IMessage {

    private float noise;

    /** For Forge, which fills it in from the packet. */
    public NoiseMessage() {}

    NoiseMessage(float noise) {
        this.noise = noise;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        noise = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeFloat(noise);
    }

    public static class Handler implements IMessageHandler<NoiseMessage, IMessage> {

        /** Runs on the network thread, so it only stores the value. */
        @Override
        public IMessage onMessage(NoiseMessage message, MessageContext context) {
            AvalancheView.noise = new AvalancheView.Heard(message.noise);
            return null;
        }
    }
}
