package com.kai.ui

import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Base64

/**
 * The icons of Hypixel's own menus and NPCs, which are no SkyBlock item: the bags of Your Bags, the Bazaar, the
 * Auction Master... Nobody publishes them, so they are kept here by hand: a head by its skin on
 * textures.minecraft.net, or the Minecraft item the menu shows.
 */
object MenuIcons {
    private val heads = listOf(
        // Your Bags and other menus
        "§aSack of Sacks" to "80a077e248d142772ea800864f8c578b9d36885b29daf836b64a706882b6ec10",
        "§aAccessory Bag" to "1a11a7f11bcd5784903c5201d08261c4df8379109d6e611c1cd3ededf031afed",
        "§aPotion Bag" to "2fc626b3a12d099c44da04b5f15c95f2e360e0789bccecf842ef09c72b93d842",
        "§aQuiver" to "44e1843df8f91a7033e4c810f10b003e07ade5100079ac44df74a4e46a489447",
        "§aFishing Bag" to "eab810b1b4ff598d1d99336e71da4e356d3ad321e169dbd1fa9d506aae61717d",
        "§aPersonal Bank" to "e36e94f6c34a35465fce4a90f2e25976389eb9709a12273574ff70fd4daa6852",
        "§6Bazaar" to "c232e3820897429157619b0ee099fec0628f602fff12b695de54aef11d923ad7",
        "§aMuseum" to "438cf3f8e54afc3b3f91d20a49f324dca1486007fe545399055524c17941f4dc",
        "§5Heart of the Mountain" to "86f06eaa3004aeed09b3d5b45d976de584e691c0e9cade133635de93d23b9edb",
        // NPCs
        "§6Auction Master" to "31971d796dc4dc9af38cc97067963de4ed2bf999224257416dfb841488fd9e0d",
        "§6Auction Agent" to "8e2e182e24f3e3665338dbdc62e24551a5ccc4119fef3b5f8d4ea4e9edf450c1",
        "§6Bazaar Agent" to "6c9453b589e177670d86f3e5d4f1713133ad792bf8c54fa61d07b5044d57db99",
        "§6Banker" to "3f1e8f9f5cea7baf56d9e0791057a7b23e79356e7683ed3f4760eaa6fc5dc4b1",
        "§6Elizabeth" to "9017b6acf22deb1686293d7cccffe40901aa5aa4a6fa90f8e1217114e1d37302",
        "§6Madame Goldsworth" to "b7e0fc8df9067d393c977f1f34025634223db145e9403dc32c311889e3365965",
        "§fHub Selector" to "5314d27844eadea55035e350575a19ea0e44c155e08bdcaa1091ea1143b6ed83",
        "§fBingo" to "d4cd9c707c7092d4759fe2b2b6a713215b6e39919ec4e7afb1ae2b6f8576674c",
        "§5Maddox the Slayer" to "738c687dd8887c509d55865ebb62ab6087ef743e9425cd5dc6b4c7b93b747ff2",
        "§fBuilder" to "c8ccd4fdf58b30aa83017cfa5fed977196c024c8d1a276004e9068e8ecbb0b79",
        "§fBlacksmith" to "7dfa07fd1244eb8945f4ededd00426750b77ef5dfbaf03ed775633459ece415a",
        "§fWeaponsmith" to "af3f7a69c9a7ad95e90f212da304990c8be36e93197db874c2b0fe08106e323b",
        "§fAlchemist" to "fce6604157fc4ab5591e4bcf507a749918ee9c41e357d47376e0ee7342074c90",
        "§fLibrarian" to "e66a53fc707ce1ff88a576ef40200ce8d49fae4acad1e3b3789c7d1cc1cc541a",
        "§fAdventurer" to "8d34f38c1bb106e11908ad3cc90162c18b863d678265c84a84a358903f8f7a1c",
        "§fFarm Merchant" to "83903844873998fdca8f95c23b06e1095494fdff2cf33824a5c560e4654274fc",
        "§fMining Merchant" to "608990656492d722a8ea896b816d01911368b387a2ac4bc74f70a0aedd7eb7f8",
        "§fLumber Merchant" to "7c4f1befa02b09fa349f02986fb4f4b520cb81a0c52ffbb5bddd0740b0f030f5",
        "§fFishing Merchant" to "52c4ee0479b901f177c286895da310a806dfe897c9a8678b9de88abbb1bff4b1",
        "§fRosetta" to "4103073f716ffd371882d94ba5af0e5e5c0d37619c4a1dba5996afd73225873b",
        "§aKat" to "eaae812775706b56596683486abeaf857ea1c068cb34a8bc1de9a57c638cf411",
        "§aBea" to "e3c34b9e51f352d6c69c821a1fc29f500509803a1eec024c387015b5c43c773a",
        "§aGeorge" to "99bb13737979f98ba236e37ae48fd5dddedba719ec62068e8ac962abf7e07d83",
        "§aAnita" to "4d4e9d2a8c88d0efd750e852732ba05fa3f302e204e2bdc88dad605e2557e2a6",
        "§aJacob" to "7b8bb1b48f4babc67ce39547208fdbed722ca598cdf30681e367c6247cab1918",
        "§dTia the Fairy" to "73f072940a942b953a3f9d1391ff342b7d19076f7a1a3e944040d6420c7d4980",
        "§fArchaeologist" to "685e83a09951a2c2db78360bc9546bb0d454975b5e5a344ca1daff408a67e9f1",
        "§fAgatha" to "dd2180e4bd153cb49ba4906098604c17858ea4516ffbf04cfe50feae4be476f2",
        "§fPearl Dealer" to "77f7b51ca6966be2decfeb3d585d2d654193b03cb8c13658a4369b5914dfe86c",
        "§cKuudra Gatekeeper" to "ff94b7e38d8a2d4049e7b1eb43fca78ab424c56980ec4b8debcba10347a726e7",
    )

    /** The SkyBlock Menu buttons that are a Minecraft item. */
    private val items = listOf(
        "§aYour Skills" to Items.DIAMOND_SWORD,
        "§aCollections" to Items.PAINTING,
        "§aRecipe Book" to Items.BOOK,
        "§aQuest Log" to Items.WRITABLE_BOOK,
        "§aCalendar and Events" to Items.CLOCK,
        "§aStorage" to Items.CHEST,
        "§aEnder Chest" to Items.ENDER_CHEST,
        "§aPets" to Items.BONE,
        "§aWardrobe" to Items.LEATHER_CHESTPLATE,
        "§aCrafting Table" to Items.CRAFTING_TABLE,
        "§aTrades" to Items.EMERALD,
        "§aProfile Management" to Items.NAME_TAG,
        "§6Auction House" to Items.GOLDEN_HORSE_ARMOR,
    )

    private val colorCode = Regex("§.")

    /** The id an icon is saved under: "MENU_ACCESSORY_BAG". */
    private fun idOf(name: String) =
        "MENU_" + name.replace(colorCode, "").uppercase().replace(Regex("[^A-Z0-9]+"), "_").trim('_')

    val entries: List<IconCatalog.Entry> by lazy {
        heads.map { (name, hash) -> IconCatalog.Entry(idOf(name), name, IconCatalog.Category.MENU) { IconCatalog.headStack(textureOf(hash)) } } +
            items.map { (name, item) -> IconCatalog.Entry(idOf(name), name, IconCatalog.Category.MENU) { ItemStack(item) } }
    }

    /** The texture value a head with this skin carries. */
    private fun textureOf(hash: String): String = Base64.getEncoder().encodeToString(
        "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/$hash\"}}}".toByteArray(),
    )
}
