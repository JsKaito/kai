package com.kai.mixin;

import com.kai.features.qol.ScrollableTooltips;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Where an item's tooltip goes: moved up or down by {@link ScrollableTooltips} (Alt + mouse wheel). */
@Mixin(DefaultTooltipPositioner.class)
public abstract class TooltipPositionerMixin {
    @Inject(method = "positionTooltip", at = @At("RETURN"), cancellable = true)
    private void kai$scroll(int screenWidth, int screenHeight, int mouseX, int mouseY, int tooltipWidth, int tooltipHeight, CallbackInfoReturnable<Vector2ic> cir) {
        cir.setReturnValue(ScrollableTooltips.adjust(cir.getReturnValue(), screenHeight, tooltipWidth, tooltipHeight));
    }
}
