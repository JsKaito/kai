package com.kai.mixin;

import com.kai.api.minecraft.RenderEvents;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides the player's hand and held item while a cutscene owns the screen, so nothing is drawn over it
 * (see {@link RenderEvents#getCutsceneActive()}).
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void kai$hideHandDuringCutscene(CallbackInfo ci) {
        if (RenderEvents.INSTANCE.getCutsceneActive()) ci.cancel();
    }
}
