package com.kai.ui.anim

import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundSource

/**
 * A sound played by a cutscene. Like SkyHanni's warning sounds, it plays at its own volume whatever the player's
 * volume sliders are (a full mute is still respected): see the mod's SoundEngineMixin. Not attenuated, centered on
 * the player.
 */
class CutsceneSound(event: SoundEvent, pitch: Float, volume: Float) : SimpleSoundInstance(
    event.location(),
    SoundSource.UI,
    volume,
    pitch,
    SoundInstance.createUnseededRandom(),
    false,
    0,
    SoundInstance.Attenuation.NONE,
    0.0,
    0.0,
    0.0,
    true,
) {
    companion object {
        fun play(event: SoundEvent, pitch: Float, volume: Float) {
            Minecraft.getInstance().soundManager.play(CutsceneSound(event, pitch.coerceIn(0.5f, 2f), volume.coerceIn(0f, 1f)))
        }

        /** The volume to really play [sound] at: its own, unless the game is fully muted. */
        @JvmStatic
        fun volumeFor(sound: SoundInstance, original: Float): Float {
            if (sound !is CutsceneSound || original == 0f) return original
            return sound.volume.coerceIn(0f, 1f)
        }
    }
}
