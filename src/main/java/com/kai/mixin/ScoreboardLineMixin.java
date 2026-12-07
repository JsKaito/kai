package com.kai.mixin;

import com.kai.features.qol.BitsFeatures;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The text of every line of the SkyBlock sidebar goes through here, to add the bits available to the Bits line. The
 * sidebar is still drawn by Minecraft, so it looks exactly as before.
 */
// 26.2 moved the HUD from Gui to Hud
//? if >=26.2 {
@Mixin(net.minecraft.client.gui.Hud.class)
//?} else {
/*@Mixin(net.minecraft.client.gui.Gui.class)
*///?}
public abstract class ScoreboardLineMixin {
    @Redirect(
        method = "lambda$displayScoreboardSidebar$1",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"
        )
    )
    private MutableComponent kai$bitsAvailable(Team team, Component name) {
        return BitsFeatures.scoreboardLine(PlayerTeam.formatNameForTeam(team, name));
    }
}
