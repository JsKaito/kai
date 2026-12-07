package com.kai

import com.kai.config.ConfigManager
import com.kai.config.KaiConfig
import com.kai.module.ModuleLoader
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/**
 * Entry point of the mod. Loads the config, then finds and registers every @KaiModule.
 */
object Kai : ClientModInitializer {
    const val MOD_ID = "kai"
    const val MOD_NAME = "Kai"

    val VERSION: String by lazy {
        FabricLoader.getInstance().getModContainer(MOD_ID).map { it.metadata.version.friendlyString }.orElse("dev")
    }

    val logger: Logger = LoggerFactory.getLogger(MOD_NAME)

    val isDevEnvironment: Boolean get() = FabricLoader.getInstance().isDevelopmentEnvironment

    /** The config of all features. Example: `Kai.config.general.priceSource` */
    val config: KaiConfig get() = ConfigManager.config

    override fun onInitializeClient() {
        moveOldConfig()
        ConfigManager.load()
        ModuleLoader.loadAll()
        logger.info("$MOD_NAME $VERSION initialized")
    }

    /** The mod was called KaiAddons: its config folder (config/kaiaddons) becomes config/kai the first time. */
    private fun moveOldConfig() {
        val configDir = FabricLoader.getInstance().configDir
        val old = configDir.resolve("kaiaddons")
        val new = configDir.resolve(MOD_ID)
        if (!java.nio.file.Files.isDirectory(old) || java.nio.file.Files.exists(new)) return
        runCatching { java.nio.file.Files.move(old, new) }
            .onSuccess { logger.info("Moved the old config folder config/kaiaddons to config/$MOD_ID") }
            .onFailure { logger.error("Could not move config/kaiaddons to config/$MOD_ID", it) }
    }
}
