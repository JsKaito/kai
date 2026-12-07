package com.kai.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a chest screen's window starts, to draw over its slots (slot positions are relative to it). */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int kai$getLeftPos();

    @Accessor("hoveredSlot")
    net.minecraft.world.inventory.Slot kai$getHoveredSlot();

    @Accessor("topPos")
    int kai$getTopPos();

    @Accessor("imageWidth")
    int kai$getImageWidth();

    @Accessor("imageHeight")
    int kai$getImageHeight();
}
