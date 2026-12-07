package com.kai.mixin;

import com.kai.data.ParticleData;
import com.kai.data.ServerStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    /** The answer to a ping request the mod sent, to measure the ping. */
    @Inject(method = "handlePongResponse", at = @At("HEAD"))
    private void kai$onPong(ClientboundPongResponsePacket packet, CallbackInfo ci) {
        ServerStats.onPong(packet.time());
    }

    /** Particles the server spawns, like the ones of Griffin burrows; features can hide them. */
    @Inject(method = "handleParticleEvent", at = @At("HEAD"), cancellable = true)
    private void kai$onParticle(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        boolean hidden;
        //? if >=26.3 {
        hidden = ParticleData.onPacket(packet.particle(), packet.x(), packet.y(), packet.z(), packet.xDist(), packet.yDist(), packet.zDist(), packet.xMaxSpeed(), packet.count());
        //?} else {
        /*hidden = ParticleData.onPacket(packet.getParticle(), packet.getX(), packet.getY(), packet.getZ(), packet.getXDist(), packet.getYDist(), packet.getZDist(), packet.getMaxSpeed(), packet.getCount());
        *///?}
        if (hidden) ci.cancel();
    }

    /** Hypixel opens a menu: the Fast Travel menu is replaced by the warp map before it is ever shown. */
    @Inject(method = "handleOpenScreen", at = @At("HEAD"), cancellable = true)
    private void kai$onOpenScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        // The packet comes first on the network thread, then again on the game thread
        if (!Minecraft.getInstance().isSameThread()) return;
        if (com.kai.features.qol.warpmenu.WarpMenu.replaceMenu(packet.getTitle().getString(), packet.getContainerId())) ci.cancel();
    }

    /** A menu was just opened, before its first frame: Porhtal's menu is covered by the Rift's map right away. */
    @Inject(method = "handleOpenScreen", at = @At("TAIL"))
    private void kai$afterOpenScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isSameThread()) return;
        com.kai.features.qol.warpmenu.WarpMenu.menuOpened(packet.getTitle().getString());
    }

    /** Items of a menu changed: the inventory events are posted right then, not at the next tick. */
    @Inject(method = "handleContainerSetSlot", at = @At("TAIL"))
    private void kai$onSetSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        com.kai.data.InventoryData.onContainerPacket();
    }

    @Inject(method = "handleContainerContent", at = @At("TAIL"))
    private void kai$onContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread()) com.kai.features.qol.warpmenu.WarpMenu.menuItems(packet.containerId(), packet.items());
        com.kai.data.InventoryData.onContainerPacket();
    }
}
