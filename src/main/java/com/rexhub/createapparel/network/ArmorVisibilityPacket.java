package com.rexhub.createapparel.network;

import com.rexhub.createapparel.apparel.ApparelCapabilities;
import com.rexhub.createapparel.apparel.ArmorVisibilitySlot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

public record ArmorVisibilityPacket(int slotId, int visible) {
    private static final ArmorVisibilitySlot[] SLOTS = ArmorVisibilitySlot.values();

    public ArmorVisibilityPacket(ArmorVisibilitySlot slot, boolean visible) {
        this(slot.ordinal(), visible ? 1 : 0);
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(slotId);
        buffer.writeByte(visible);
    }

    public static ArmorVisibilityPacket decode(FriendlyByteBuf buffer) {
        if (buffer.readableBytes() != 2) {
            return new ArmorVisibilityPacket(-1, -1);
        }
        return new ArmorVisibilityPacket(buffer.readUnsignedByte(), buffer.readUnsignedByte());
    }

    boolean valid() {
        return slotId >= 0 && slotId < SLOTS.length && (visible == 0 || visible == 1);
    }

    public void handle(ServerPlayer sender) {
        if (!valid()) return;
        ApparelCapabilities.get(sender).ifPresent(inventory ->
                inventory.setArmorVisibility(SLOTS[slotId], visible == 1));
    }
}
