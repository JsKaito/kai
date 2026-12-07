package com.kai.mixin;

import com.kai.events.inventory.SlotClickEvent;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every click in a menu goes through here before it is sent: it posts a {@link SlotClickEvent}, like SkyHanni does. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Unique
    private static boolean kai$rerouting = false;

    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void kai$onContainerInput(int containerId, int slotId, int button, ContainerInput type, Player player, CallbackInfo ci) {
        if (kai$rerouting) return;
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == null || menu.containerId != containerId) return;
        Slot slot = slotId >= 0 && slotId < menu.slots.size() ? menu.slots.get(slotId) : null;
        SlotClickEvent event = new SlotClickEvent(containerId, slotId, slot, slot == null ? null : slot.getItem(), type, menu.getCarried(), button);
        event.post();
        if (event.isCancelled()) {
            ci.cancel();
        } else if (event.getPickblock() && type != ContainerInput.CLONE) {
            kai$rerouting = true;
            try {
                ((MultiPlayerGameMode) (Object) this).handleContainerInput(containerId, slotId, 2, ContainerInput.CLONE, player);
            } finally {
                kai$rerouting = false;
            }
            ci.cancel();
        }
    }
}
