package com.seasonalchanges.avalanche;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * Server to client: where an avalanche is, for its sound and powder. {@link #CRACK} is the warning at the trigger
 * point,
 * {@link #RUNNING} carries the front, and {@link #ENDED} says it has stopped.
 */
public class AvalancheMessage implements IMessage {

    public static final byte CRACK = 0;
    public static final byte RUNNING = 1;
    public static final byte ENDED = 2;
    /** Most points of a front sent. */
    static final int MAX_POINTS = 48;

    /** One column of the moving front. */
    public static final class Point {

        public final int x;
        public final int y;
        public final int z;
        public final float directionX;
        public final float directionZ;
        public final int mass;

        Point(int x, int y, int z, float directionX, float directionZ, int mass) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.directionX = directionX;
            this.directionZ = directionZ;
            this.mass = mass;
        }
    }

    private static final Point[] NONE = new Point[0];
    private static final float HEADING = 127;

    private byte state;
    private int id;
    private int x;
    private int y;
    private int z;
    private int mass;
    private Point[] points = NONE;

    /** For Forge, which fills it in from the packet. */
    public AvalancheMessage() {}

    AvalancheMessage(byte state, int id, int x, int y, int z, int mass, Point[] points) {
        this.state = state;
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.mass = mass;
        this.points = points;
    }

    /** A warning or an ending, which have no front. */
    AvalancheMessage(byte state, int id, int x, int y, int z) {
        this(state, id, x, y, z, 0, NONE);
    }

    public byte state() {
        return state;
    }

    public int id() {
        return id;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    /** All the snow moving, in layers. */
    public int mass() {
        return mass;
    }

    public Point[] points() {
        return points;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        state = buf.readByte();
        id = buf.readInt();
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        mass = buf.readInt();
        points = new Point[buf.readUnsignedByte()];
        for (int i = 0; i < points.length; i++) {
            points[i] = new Point(
                x + buf.readShort(),
                y + buf.readShort(),
                z + buf.readShort(),
                buf.readByte() / HEADING,
                buf.readByte() / HEADING,
                buf.readUnsignedShort());
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(state);
        buf.writeInt(id);
        buf.writeInt(x);
        buf.writeInt(y);
        buf.writeInt(z);
        buf.writeInt(mass);
        buf.writeByte(points.length);
        for (Point point : points) {
            buf.writeShort(point.x - x);
            buf.writeShort(point.y - y);
            buf.writeShort(point.z - z);
            buf.writeByte(Math.round(point.directionX * HEADING));
            buf.writeByte(Math.round(point.directionZ * HEADING));
            buf.writeShort(Math.min(point.mass, 0xFFFF));
        }
    }

    public static class Handler implements IMessageHandler<AvalancheMessage, IMessage> {

        /** Runs on the network thread, so it only queues the message. */
        @Override
        public IMessage onMessage(AvalancheMessage message, MessageContext context) {
            AvalancheView.news.add(message);
            return null;
        }
    }
}
