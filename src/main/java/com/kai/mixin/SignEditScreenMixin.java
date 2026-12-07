package com.kai.mixin;

import com.kai.access.SignEditAccess;
import com.kai.features.qol.SignCalculator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sign calculator: shows the result of the math typed in a number sign, and puts the result in the sign right before
 * it is sent to the server (the sign is sent when the screen is removed, by Done, Escape or Enter).
 * Also lets the mod write in the sign ({@link SignEditAccess}): the bazaar order book and amount presets, Flip Helper.
 */
@Mixin(AbstractSignEditScreen.class)
public abstract class SignEditScreenMixin extends Screen implements SignEditAccess {
    @Shadow
    @Final
    private String[] messages;

    @Shadow
    private int line;

    @Shadow
    @Final
    private TextFieldHelper signField;

    @Shadow
    private void setMessage(String message) {
    }

    @Shadow
    private void onDone() {
    }

    protected SignEditScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void kai$renderResult(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        SignCalculator.render(graphics, messages, this.width);
    }

    /** "lbin" in an auction price sign: it stays open until the live lowest BIN is in it. */
    @Inject(method = "onDone", at = @At("HEAD"), cancellable = true)
    private void kai$holdDone(CallbackInfo ci) {
        if (com.kai.features.trading.AuctionLbin.holdDone((AbstractSignEditScreen) (Object) this)) ci.cancel();
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void kai$applyResult(CallbackInfo ci) {
        SignCalculator.apply(messages);
    }

    /** While a saved bazaar amount is being named, the keys go to its name and not to the sign. */
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void kai$nameKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (com.kai.features.trading.BazaarSigns.keyPressed(event)) cir.setReturnValue(true);
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void kai$nameChars(net.minecraft.client.input.CharacterEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (com.kai.features.trading.BazaarSigns.charTyped(event)) cir.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void kai$enterCloses(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (event.isConfirmation() && SignCalculator.closesWithEnter(messages)) {
            this.onClose();
            cir.setReturnValue(true);
        }
    }

    @Override
    public String[] kai$lines() {
        return messages;
    }

    @Override
    public void kai$setFirstLine(String value) {
        this.line = 0;
        this.setMessage(value);
        this.signField.setCursorToEnd();
    }

    @Override
    public void kai$setLine(int index, String value) {
        this.line = index;
        this.setMessage(value);
        this.line = 0;
        this.signField.setCursorToEnd();
    }

    @Override
    public void kai$done() {
        this.onDone();
    }
}
