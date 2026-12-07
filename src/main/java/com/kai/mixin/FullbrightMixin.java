package com.kai.mixin;

import com.kai.Kai;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fullbright: the light map is made as with full Night Vision, without the effect. */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class FullbrightMixin {
    @Inject(method = "extract", at = @At("RETURN"))
    private void kai$fullbright(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (!state.needsUpdate || !Kai.INSTANCE.getConfig().getQol().getVisual().getFullbright()) return;
        state.nightVisionEffectIntensity = 1f;
        state.darknessEffectScale = 0f;
    }
}
