package com.seasonalchanges.blizzard;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server to client: how strong the blizzard is and where the wind blows. */
public class BlizzardMessage implements IMessage {

    private float intensity;
    private float windAngle;

    /** For Forge, which fills it in from the packet. */
    public BlizzardMessage() {}

    BlizzardMessage(float intensity, float windAngle) {
        this.intensity = intensity;
        this.windAngle = windAngle;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        intensity = buf.readFloat();
        windAngle = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeFloat(intensity);
        buf.writeFloat(windAngle);
    }

    public static class Handler implements IMessageHandler<BlizzardMessage, IMessage> {

        /** Runs on the network thread, so it only stores the values. */
        @Override
        public IMessage onMessage(BlizzardMessage message, MessageContext context) {
            BlizzardView.intensity = message.intensity;
            BlizzardView.windAngle = message.windAngle;
            return null;
        }
    }
}
