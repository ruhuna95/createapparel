package com.rexhub.createapparel.perf.counters;

import com.rexhub.createapparel.perf.CommerceTrace;
import com.rexhub.createapparel.perf.Probe;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerGamePacketListenerImpl.class, remap = false)
abstract class Packets {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"))
    private void apparel$send(Packet<?> packet, PacketSendListener listener, CallbackInfo ci) {
        if (Probe.measuringServer()) apparel$measure(packet);
    }

    @Unique
    private static void apparel$measure(Packet<?> packet) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (var child : bundle.subPackets()) apparel$measure(child);
            return;
        }
        CommerceTrace.add("outbound", 1);
        String group;
        if (packet instanceof ClientboundCustomPayloadPacket payload)
            group = "payload." + payload.getIdentifier().getNamespace();
        else if (packet instanceof ClientboundBlockEntityDataPacket) group = "blockEntity";
        else if (packet instanceof ClientboundSetEntityDataPacket) group = "entityData";
        else if (packet instanceof ClientboundMoveEntityPacket || packet instanceof ClientboundRotateHeadPacket
                || packet instanceof ClientboundTeleportEntityPacket || packet instanceof ClientboundSetEntityMotionPacket)
            group = "motion";
        else return;
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.write(buf);
            CommerceTrace.add(group + "Packets", 1);
            CommerceTrace.add(group + "Bytes", buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
