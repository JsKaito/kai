package com.kai.mixin;

import com.kai.features.qol.ScrollableTooltips;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Moves the whole drawing of an item tooltip by the scroll of {@link ScrollableTooltips}. Done here and not in the
 * tooltip's position because other mods (Stfu) clamp that position to the screen, which would stop the tooltip at the edge.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorTooltipMixin {
    @Inject(method = "tooltip", at = @At("HEAD"))
    private void kai$shiftStart(CallbackInfo ci) {
        float shift = ScrollableTooltips.shift();
        ((GuiGraphicsExtractor) (Object) this).pose().pushMatrix();
        ((GuiGraphicsExtractor) (Object) this).pose().translate(0f, shift);
    }

    @Inject(method = "tooltip", at = @At("RETURN"))
    private void kai$shiftEnd(CallbackInfo ci) {
        ((GuiGraphicsExtractor) (Object) this).pose().popMatrix();
    }
}
