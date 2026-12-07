package com.kai.mixin;

import com.kai.api.minecraft.GlowAccessor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets the mod make any entity glow in a color of its choice (the outline of rare Diana mobs), like Skyblock Overhaul.
 * The injections are only for 26.1: on 26.2 and later the glow has no effect and the mod draws a box instead.
 */
@Mixin(Entity.class)
public abstract class EntityGlowMixin implements GlowAccessor {
    @Unique
    private boolean kai$glowing;
    @Unique
    private int kai$glowColor = 0xFFFFFF;

    //? if <26.2 {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void kai$teamColor(CallbackInfoReturnable<Integer> cir) {
        if (kai$glowing) cir.setReturnValue(kai$glowColor);
    }

    @Inject(method = "isCurrentlyGlowing", at = @At("HEAD"), cancellable = true)
    private void kai$currentlyGlowing(CallbackInfoReturnable<Boolean> cir) {
        if (kai$glowing) cir.setReturnValue(true);
    }
    //?}

    @Override
    public void kai$setGlow(boolean glowing, int rgb) {
        kai$glowing = glowing;
        kai$glowColor = rgb;
    }
}
