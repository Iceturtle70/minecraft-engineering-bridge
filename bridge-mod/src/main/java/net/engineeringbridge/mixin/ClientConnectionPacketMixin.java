package net.engineeringbridge.mixin;

import io.netty.channel.ChannelHandlerContext;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Traces live C2S and S2C packets on the client network connection when packet tracing is enabled.
 */
@Mixin(ClientConnection.class)
public abstract class ClientConnectionPacketMixin {
    @Shadow
    public abstract NetworkSide getSide();

    @Inject(
        method = "send(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/PacketCallbacks;Z)V",
        at = @At("HEAD")
    )
    private void bridge$onSendPacket(Packet<?> packet, PacketCallbacks callbacks, boolean flush, CallbackInfo ci) {
        if (!BridgeRuntimeHooks.isPacketTracingEnabled() || packet == null) {
            return;
        }
        try {
            if (this.getSide() != NetworkSide.CLIENTBOUND) {
                return;
            }
            var packetType = packet.getPacketId();
            String id = packetType != null && packetType.id() != null
                ? packetType.id().toString()
                : packet.getClass().getSimpleName();
            String channel = packetType != null ? packetType.side().name() : "PLAY";
            BridgeRuntimeHooks.recordPacket("SERVERBOUND", id, 0, packet.getClass().getSimpleName(), channel);
        } catch (Throwable ignored) {}
    }

    @Inject(
        method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/packet/Packet;)V",
        at = @At("HEAD")
    )
    private void bridge$onReceivePacket(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        if (!BridgeRuntimeHooks.isPacketTracingEnabled() || packet == null) {
            return;
        }
        try {
            if (this.getSide() != NetworkSide.CLIENTBOUND) {
                return;
            }
            var packetType = packet.getPacketId();
            String id = packetType != null && packetType.id() != null
                ? packetType.id().toString()
                : packet.getClass().getSimpleName();
            String channel = packetType != null ? packetType.side().name() : "PLAY";
            BridgeRuntimeHooks.recordPacket("CLIENTBOUND", id, 0, packet.getClass().getSimpleName(), channel);
        } catch (Throwable ignored) {}
    }
}
