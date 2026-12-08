package com.kai.mixin;

import com.kai.events.render.SlotRenderHooks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks of a menu's slot drawing, like SkyHanni's BackgroundDrawn and ReplaceItem events: features can put a color behind
 * a slot's item and show another item in its place.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenSlotMixin {
    /** Right after the menu's background, before its window, items and tooltips: things drawn here stay behind them. */
    @Inject(method = "extractContents", at = @At("HEAD"))
    private void kai$behindMenu(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        com.kai.features.qol.InventoryButtons.drawBehind((AbstractContainerScreen<?>) (Object) this, graphics, mouseX, mouseY);
    }

    /** Right after the slots, before the carried item and tooltips (the pose is at the menu's corner). */
    @Inject(
        method = "extractContents",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;extractSlots(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V",
            shift = At.Shift.AFTER
        )
    )
    private void kai$afterSlots(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        com.kai.features.qol.SlotLocking.drawLinks((AbstractContainerScreen<?>) (Object) this, graphics, mouseX, mouseY);
    }

    /** No tooltip at all for slots a feature hides (lines added by other mods would still draw an empty box). */
    @Inject(method = "extractTooltip", at = @At("HEAD"), cancellable = true)
    private void kai$hideTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        Slot hovered = ((AbstractContainerScreenAccessor) (Object) this).kai$getHoveredSlot();
        if (hovered != null && hovered.hasItem() && !(hovered.container instanceof net.minecraft.world.entity.player.Inventory) && com.kai.features.experiments.ExperimentsAddonsHelper.hidesTooltip(hovered.getItem())) ci.cancel();
    }

    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void kai$slotBackground(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        SlotRenderHooks.background((AbstractContainerScreen<?>) (Object) this, graphics, slot);
    }

    @Inject(
        method = "extractSlot",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V"
        )
    )
    private void kai$slotForeground(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        SlotRenderHooks.foreground((AbstractContainerScreen<?>) (Object) this, graphics, slot);
    }

    @ModifyExpressionValue(
        method = "extractSlot",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/Slot;getItem()Lnet/minecraft/world/item/ItemStack;")
    )
    private ItemStack kai$replaceItem(ItemStack original, @Local(argsOnly = true) Slot slot) {
        return SlotRenderHooks.replace((AbstractContainerScreen<?>) (Object) this, slot, original);
    }
}
