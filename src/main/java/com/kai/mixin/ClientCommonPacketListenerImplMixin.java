package com.kai.mixin;

import com.kai.data.ServerStats;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hypixel sends a ping packet every server tick: their spacing is the server's TPS. */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerImplMixin {
    @Inject(method = "handlePing", at = @At("HEAD"))
    private void kai$onPing(ClientboundPingPacket packet, CallbackInfo ci) {
        ServerStats.onServerTick(packet.getId());
    }
}
