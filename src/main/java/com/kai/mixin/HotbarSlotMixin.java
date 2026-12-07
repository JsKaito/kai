package com.kai.mixin;

import com.kai.features.qol.ItemRarityBackground;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The rarity color behind each item of the hotbar on the HUD, drawn right before the item itself. */
// 26.2 moved the hotbar from Gui to Hud
//? if >=26.2 {
@Mixin(net.minecraft.client.gui.Hud.class)
//?} else {
/*@Mixin(net.minecraft.client.gui.Gui.class)
*///?}
public abstract class HotbarSlotMixin {
    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void kai$rarityBehindHotbarItem(GuiGraphicsExtractor context, int x, int y, DeltaTracker deltaTracker,
                                                  Player player, ItemStack stack, int seed, CallbackInfo ci) {
        ItemRarityBackground.drawOnHotbar(context, x, y, stack);
    }

    /** The star of protected items, over the item. */
    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void kai$protectedStar(GuiGraphicsExtractor context, int x, int y, DeltaTracker deltaTracker,
                                         Player player, ItemStack stack, int seed, CallbackInfo ci) {
        com.kai.features.qol.SlotLocking.drawOnHotbar(context, x, y);
        com.kai.features.qol.ItemProtection.drawOnHotbar(context, x, y, stack);
    }
}
