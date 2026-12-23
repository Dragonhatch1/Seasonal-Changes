package com.seasonalchanges.avalanche;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server to client: which way this player is being dragged, and how hard, from 0 to 1. */
public class CarriedMessage implements IMessage {

    private float directionX;
    private float directionZ;
    private float force;

    /** For Forge, which fills it in from the packet. */
    public CarriedMessage() {}

    CarriedMessage(float directionX, float directionZ, float force) {
        this.directionX = directionX;
        this.directionZ = directionZ;
        this.force = force;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        directionX = buf.readFloat();
        directionZ = buf.readFloat();
        force = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeFloat(directionX);
        buf.writeFloat(directionZ);
        buf.writeFloat(force);
    }

    public static class Handler implements IMessageHandler<CarriedMessage, IMessage> {

        /** Runs on the network thread, so it only stores the value. */
        @Override
        public IMessage onMessage(CarriedMessage message, MessageContext context) {
            AvalancheView.carried = new AvalancheView.Carried(message.directionX, message.directionZ, message.force);
            return null;
        }
    }
}
