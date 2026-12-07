package com.kai.mixin;

import com.kai.api.minecraft.RenderEvents;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The chat cannot be opened while a cutscene owns the screen (T, / or anything else that opens it), so it does not
 * cover the cutscene or show the loot message before the reveal. Escape skips the cutscene instead of pausing.
 */
// 26.2 moved opening the chat and screens from Minecraft to Gui
//? if >=26.2 {
@Mixin(net.minecraft.client.gui.Gui.class)
//?} else {
/*@Mixin(net.minecraft.client.Minecraft.class)
*///?}
public abstract class GuiMixin {
    @Inject(method = "openChatScreen", at = @At("HEAD"), cancellable = true)
    private void kai$noChatDuringCutscene(CallbackInfo ci) {
        if (RenderEvents.INSTANCE.isChatBlocked()) ci.cancel();
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void kai$noChatScreenDuringCutscene(Screen screen, CallbackInfo ci) {
        if (screen instanceof ChatScreen && RenderEvents.INSTANCE.isChatBlocked()) ci.cancel();
        // Escape during a cutscene skips it instead of opening the pause menu
        if (screen instanceof PauseScreen && RenderEvents.INSTANCE.getCutsceneActive()) {
            ci.cancel();
            RenderEvents.INSTANCE.requestSkip();
        }
    }
}
