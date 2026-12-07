package com.kai.mixin;

import com.kai.features.qol.Shortcuts;
import com.kai.ui.ScreenKeys;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The moment a key goes down, before the game handles it, so a shortcut runs right away and only if no menu or chat
 * is open at that moment. Text typed in the mod's panels over menus ({@link ScreenKeys}) is taken here too.
 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void kai$keyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        Shortcuts.onKeyPress(action, event.key());
        if (ScreenKeys.onKey(action, event)) ci.cancel();
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void kai$charTyped(long window, CharacterEvent event, CallbackInfo ci) {
        if (ScreenKeys.onChar(event)) ci.cancel();
    }
}
