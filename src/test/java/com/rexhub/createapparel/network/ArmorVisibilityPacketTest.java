package com.rexhub.createapparel.network;

import com.rexhub.createapparel.apparel.ArmorVisibilitySlot;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArmorVisibilityPacketTest {
    @Test
    void acceptsOnlyCompleteSlotAndBooleanPairs() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var slot : ArmorVisibilitySlot.values()) {
                for (boolean visible : new boolean[]{false, true}) {
                    var packet = new ArmorVisibilityPacket(slot, visible);
                    packet.encode(buffer);
                    var decoded = ArmorVisibilityPacket.decode(buffer);
                    assertTrue(decoded.valid());
                    assertEquals(packet, decoded);
                }
            }
            for (byte[] invalid : new byte[][]{{}, {1}, {4, 1}, {-1, 0}, {0, 2}, {1, -1}, {0, 1, 0}}) {
                buffer.clear();
                buffer.writeBytes(invalid);
                assertFalse(ArmorVisibilityPacket.decode(buffer).valid());
            }
        } finally {
            buffer.release();
        }
    }
}
