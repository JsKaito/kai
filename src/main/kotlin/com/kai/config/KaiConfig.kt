package com.kai.config

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.config.features.diana.DianaConfig
import com.kai.config.features.experiments.ExperimentsConfig
import com.kai.config.features.fishing.FishingConfig
import com.kai.config.features.foraging.ForagingConfig
import com.kai.config.features.garden.GardenConfig
import com.kai.config.features.general.GeneralConfig
import com.kai.config.features.gui.GuiConfig
import com.kai.config.features.mining.MiningConfig
import com.kai.config.features.presets.PresetsConfig
import com.kai.config.features.party.PartyCommandsConfig
import com.kai.config.features.qol.CommandsConfig
import com.kai.config.features.qol.InventoryConfig
import com.kai.config.features.qol.QolConfig
import com.kai.config.features.rift.RiftConfig
import com.kai.config.features.rng.RngAnimationsConfig
import com.kai.config.features.slayer.SlayerConfig
import io.github.notenoughupdates.moulconfig.Config
import io.github.notenoughupdates.moulconfig.annotations.Category
import io.github.notenoughupdates.moulconfig.common.text.StructuredText

/**
 * Root of the config shown in /kai. Each category is a class in config/features.
 * Add a new category as a field here, with @Expose (saved to disk) and @Category (shown in the GUI).
 */
class KaiConfig : Config() {
    override fun getTitle(): StructuredText = StructuredText.of("${Kai.MOD_NAME} ${Kai.VERSION}")

    override fun saveNow() = ConfigManager.saveConfig()

    override fun shouldAutoFocusSearchbar(): Boolean = false

    @Expose
    @Category(name = "General", desc = "Prices and general settings.")
    val general: GeneralConfig = GeneralConfig()

    @Expose
    @Category(name = "GUI", desc = "Widget positions and the look of the mod.")
    val gui: GuiConfig = GuiConfig()

    @Expose
    @Category(name = "Inventory", desc = "Your inventory, its buttons and the chests you open.")
    val inventory: InventoryConfig = InventoryConfig()

    @Expose
    @Category(name = "Commands & Chat", desc = "Aliases, key shortcuts and chat replies.")
    val commands: CommandsConfig = CommandsConfig()

    @Expose
    @Category(name = "Auction House", desc = "Warnings for your BIN auctions.")
    val auctionHouse: com.kai.config.features.trading.AuctionHouseConfig = com.kai.config.features.trading.AuctionHouseConfig()

    @Expose
    @Category(name = "Bazaar", desc = "Help with your bazaar orders.")
    val bazaar: com.kai.config.features.trading.BazaarConfig = com.kai.config.features.trading.BazaarConfig()

    @Expose
    @Category(name = "Party", desc = "Party invite sound and party commands.")
    val party: PartyCommandsConfig = PartyCommandsConfig()

    @Expose
    @Category(name = "RNG", desc = "Rare drop animations, RNG meters and Magic Find.")
    val rngAnimations: RngAnimationsConfig = RngAnimationsConfig()

    @Expose
    @Category(name = "QoL", desc = "Warp menu, signs, potion effects and Bits.")
    val qol: QolConfig = QolConfig()

    @Expose
    @Category(name = "Diana", desc = "Burrows, rare mobs and Diana trackers.")
    val diana: DianaConfig = DianaConfig()

    @Expose
    @Category(name = "Experiments", desc = "Experimentation Table helpers.")
    val experiments: ExperimentsConfig = ExperimentsConfig()

    @Expose
    @Category(name = "Fishing", desc = "Bite alerts, rare catches and fishing profit.")
    val fishing: FishingConfig = FishingConfig()

    @Expose
    @Category(name = "Mining", desc = "Heart of the Mountain, commissions, events and mining trackers.")
    val mining: MiningConfig = MiningConfig()

    @Expose
    @Category(name = "Foraging", desc = "Heart of the Forest helpers.")
    val foraging: ForagingConfig = ForagingConfig()

    @Expose
    @Category(name = "Garden", desc = "Garden visitors.")
    val garden: GardenConfig = GardenConfig()

    @Expose
    @Category(name = "Rift", desc = "Rift helpers.")
    val rift: RiftConfig = RiftConfig()

    @Expose
    @Category(name = "Slayer", desc = "Slayer profit tracker.")
    val slayer: SlayerConfig = SlayerConfig()

    @Expose
    @Category(name = "Presets", desc = "Save and load sets of settings.")
    val presets: PresetsConfig = PresetsConfig()

    @Expose
    @Category(name = "Debug", desc = "Try features out: simulate drops and animations.")
    val debug: com.kai.config.features.debug.DebugConfig = com.kai.config.features.debug.DebugConfig()
}
