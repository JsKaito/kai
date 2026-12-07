package com.kai.mixin;

import com.kai.ui.ScreenMouse;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mouse buttons and the wheel in menus, before the game and other mods see them, so the mod's own buttons and panels
 * drawn over a menu always get their clicks ({@link ScreenMouse}).
 */
@Mixin(value = MouseHandler.class, priority = 500)
public abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void kai$onButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (ScreenMouse.onButton(info.button(), action)) ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void kai$onScroll(long window, double scrollX, double scrollY, CallbackInfo ci) {
        if (ScreenMouse.onScroll(scrollY)) ci.cancel();
    }
}
