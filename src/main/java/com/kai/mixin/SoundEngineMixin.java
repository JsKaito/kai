package com.kai.mixin;

import com.kai.ui.anim.CutsceneSound;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Plays cutscene sounds at their own volume, whatever the volume sliders are, the way SkyHanni boosts its warning
 * sounds. A full mute is still respected. Only {@link CutsceneSound}s are touched.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
    @ModifyExpressionValue(
        method = "play",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F")
    )
    private float kai$cutsceneVolume(float original, @Local(argsOnly = true) SoundInstance sound) {
        new com.kai.events.minecraft.PlaySoundEvent(sound.getIdentifier().getPath(), sound.getPitch(), sound.getVolume()).post();
        return CutsceneSound.volumeFor(sound, original);
    }

    @ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"))
    private float kai$cutsceneVolumeOnRefresh(float original, @Local(argsOnly = true) SoundInstance sound) {
        return CutsceneSound.volumeFor(sound, original);
    }
}
