package com.seasonalchanges.water;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.server.management.PlayerManager;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeModContainer;

/**
 * Sends clients a batch of changes per chunk, in place of telling Forge about each block. Forge queues every changed
 * block of a chunk and, for each one, checks the whole queue for a duplicate. When the sea catches up, hundreds of
 * blocks change in a chunk at once, which makes that check slow, and past the clumpingThreshold Forge then sends the
 * changed sections anyway. Here a chunk with that many changes gets those sections straight away, the same packet
 * Forge would send, and a chunk with fewer gets its blocks marked for Forge as usual.
 */
final class SectionSync {

    private static final class Pending {

        final int chunkX;
        final int chunkZ;
        /** One bit per 16-high section that changed. */
        int sections;
        int count;
        /** Positions within the chunk, kept until there are enough to send sections instead. */
        final int[] positions;

        Pending(int chunkX, int chunkZ, int keep) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            positions = new int[keep];
        }
    }

    private final World world;
    private final int threshold = Math.max(1, ForgeModContainer.clumpingThreshold);
    private final Map<Long, Pending> chunks = new HashMap<Long, Pending>();
    private Pending last;

    SectionSync(World world) {
        this.world = world;
    }

    /** Notes a block changed without telling clients. */
    void changed(int x, int y, int z) {
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        Pending pending = last;
        if (pending == null || pending.chunkX != chunkX || pending.chunkZ != chunkZ) {
            Long key = ChunkKeys.key(chunkX, chunkZ);
            pending = chunks.get(key);
            if (pending == null) {
                pending = new Pending(chunkX, chunkZ, threshold);
                chunks.put(key, pending);
            }
            last = pending;
        }
        pending.sections |= 1 << (y >> 4);
        if (pending.count < threshold) pending.positions[pending.count] = y << 8 | (z & 15) << 4 | x & 15;
        pending.count++;
    }

    /** Tells clients about everything noted so far. */
    void flush() {
        for (Pending pending : chunks.values()) {
            if (pending.count < threshold) {
                int originX = pending.chunkX << 4;
                int originZ = pending.chunkZ << 4;
                for (int i = 0; i < pending.count; i++) {
                    int position = pending.positions[i];
                    world.markBlockForUpdate(originX + (position & 15), position >> 8, originZ + (position >> 4 & 15));
                }
            } else {
                sendSections(pending);
            }
        }
        chunks.clear();
        last = null;
    }

    private void sendSections(Pending pending) {
        if (!(world instanceof WorldServer)) return;
        PlayerManager players = ((WorldServer) world).getPlayerManager();
        S21PacketChunkData packet = null;
        for (Object object : world.playerEntities) {
            if (!(object instanceof EntityPlayerMP)) continue;
            EntityPlayerMP player = (EntityPlayerMP) object;
            // Players still waiting for this chunk get it whole later, changes included.
            if (!players.isPlayerWatchingChunk(player, pending.chunkX, pending.chunkZ)) continue;
            if (packet == null) packet = new S21PacketChunkData(
                world.getChunkFromChunkCoords(pending.chunkX, pending.chunkZ),
                false,
                pending.sections);
            player.playerNetServerHandler.sendPacket(packet);
        }
    }
}
