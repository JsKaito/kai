package com.kai.config.features.rift

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.Accordion
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class RiftConfig {
    @Expose
    @ConfigOption(name = "Ubik's Cube", desc = "Timer for Ubik's Cube.")
    @Accordion
    val ubikCube: UbikCubeConfig = UbikCubeConfig()
}
