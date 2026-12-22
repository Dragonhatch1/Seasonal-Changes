package com.seasonalchanges.blizzard;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server to client: how cold this player is, from 0 to 100. */
public class ColdMessage implements IMessage {

    private float cold;

    /** For Forge, which fills it in from the packet. */
    public ColdMessage() {}

    ColdMessage(float cold) {
        this.cold = cold;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        cold = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeFloat(cold);
    }

    public static class Handler implements IMessageHandler<ColdMessage, IMessage> {

        /** Runs on the network thread, so it only stores the value. */
        @Override
        public IMessage onMessage(ColdMessage message, MessageContext context) {
            BlizzardView.cold = message.cold;
            return null;
        }
    }
}
