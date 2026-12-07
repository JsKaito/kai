package com.kai.mixin;

import com.kai.features.qol.ItemProtection;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The drop key with a protected item in hand does nothing. 26.3 moved dropping to MultiPlayerGameMode. */
//? if >=26.3 {
@Mixin(net.minecraft.client.multiplayer.MultiPlayerGameMode.class)
public abstract class DropItemMixin {
    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void kai$protectItem(LocalPlayer player, boolean fullStack, CallbackInfo ci) {
        if (ItemProtection.blocksDrop(player.getMainHandItem()) || com.kai.features.qol.SlotLocking.blocksDrop()) ci.cancel();
    }
}
//?} else {
/*@Mixin(LocalPlayer.class)
public abstract class DropItemMixin {
    @Inject(method = "drop", at = @At("HEAD"), cancellable = true)
    private void kai$protectItem(boolean fullStack, CallbackInfoReturnable<Boolean> cir) {
        if (ItemProtection.blocksDrop(((LocalPlayer) (Object) this).getMainHandItem()) || com.kai.features.qol.SlotLocking.blocksDrop()) cir.setReturnValue(false);
    }
}
*///?}
