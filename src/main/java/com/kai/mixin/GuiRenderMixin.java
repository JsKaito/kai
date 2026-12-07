package com.kai.mixin;

import com.kai.api.minecraft.RenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a cutscene owns the screen, the whole HUD is skipped and only the cutscene is drawn: the vanilla HUD (hotbar,
 * health, action bar, chat, scoreboard, titles, boss bars...) and everything other mods draw on it through Fabric's
 * HUD layers (SkyHanni's overlays and titles, for one) all come from this one method.
 */
// 26.2 moved the HUD from Gui to Hud
//? if >=26.2 {
@Mixin(net.minecraft.client.gui.Hud.class)
//?} else {
/*@Mixin(net.minecraft.client.gui.Gui.class)
*///?}
public abstract class GuiRenderMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"), cancellable = true)
    private void kai$onlyTheCutscene(GuiGraphicsExtractor context, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!RenderEvents.INSTANCE.getCutsceneActive()) return;
        RenderEvents.INSTANCE.renderCutscene(context);
        ci.cancel();
    }
}
