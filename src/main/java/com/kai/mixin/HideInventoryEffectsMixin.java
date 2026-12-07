package com.kai.mixin;

import com.kai.Kai;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hide Potion Effects: the list of effects next to the inventory is not drawn, and nothing makes room for it. */
@Mixin(EffectsInInventory.class)
public abstract class HideInventoryEffectsMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void kai$hideEffects(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (Kai.INSTANCE.getConfig().getQol().getVisual().getHidePotionEffects()) ci.cancel();
    }

    @Inject(method = "canSeeEffects", at = @At("HEAD"), cancellable = true)
    private void kai$noEffects(CallbackInfoReturnable<Boolean> cir) {
        if (Kai.INSTANCE.getConfig().getQol().getVisual().getHidePotionEffects()) cir.setReturnValue(false);
    }
}
