package com.kai.mixin;

import com.kai.features.qol.KaiMainMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Kai's main menu ({@link KaiMainMenu}) over Minecraft's title screen: the panorama (drawn as the background) stays,
 * the rest is Kai's. Minecraft's buttons, and the ones other mods add, are removed and get no keys or clicks.
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void kai$removeButtons(CallbackInfo ci) {
        if (KaiMainMenu.getActive()) clearWidgets();
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void kai$render(GuiGraphicsExtractor context, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!KaiMainMenu.getActive()) return;
        KaiMainMenu.render(this, context, mouseX, mouseY);
        ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void kai$click(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (!KaiMainMenu.getActive()) return;
        if (event.button() == 0) KaiMainMenu.click(event.x(), event.y());
        cir.setReturnValue(true);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Tab and Enter would reach the hidden buttons
        if (KaiMainMenu.getActive()) return true;
        return super.keyPressed(event);
    }
}
