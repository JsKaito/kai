# Kai

Quality of life, profit trackers and helpers for **Hypixel SkyBlock**, for Fabric.

Open the config with **`/kai`**. Every feature has its own option, a search bar finds any setting, and presets let you
save, share and load whole sets of settings. The mod is in English and Spanish.

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/) for your Minecraft version.
2. Put these mods in your `mods` folder:
   - [Fabric API](https://modrinth.com/mod/fabric-api)
   - [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin)
   - [Hypixel Mod API](https://modrinth.com/mod/hypixel-mod-api)
   - Kai
3. Kai needs Java 25 and runs on Minecraft 26.1.2, 26.2 and 26.3.

## Features

### Profit trackers
- A tracker for every activity: each Slayer, Diana, every fishing spot, Vanguard Corpses, Crystal Nucleus, Ghosts and
  Experiments.
- Total and hourly profit, time, session and total, with every drop's icon, amount and value.
- Sort or hide each stat line, edit amounts by hand, and reset the session or the total.
- Works with NPC prices in Ironman.

### Diana
- **Burrows**: guesses from the spade and the arrow, several guesses at once, waypoints with colors, a line from your
  crosshair, and a key to warp to the nearest spot.
- **Rare mobs**: detection, highlight, a line to the mob, sharing with your party, Sphinx solver and alerts.
- Shame Tracker, Diana profit tracker with burrows per hour, and a summary of every event you played.

### Bazaar
- Follows your orders (top, matched, undercut, filled, expired) with one alert when they are undercut and an [Open]
  button.
- Orders HUD, order protection, price alerts, saved amounts with formulas, bookmarks, the daily limit with taxes and
  essence prices.

### Prices and crafting
- **Item prices in tooltips**: buy order, sell offer, lowest BIN, estimated value with its breakdown and NPC price.
  Hold Shift for the whole stack.
- **Raw Craft Cost**: what an item costs to craft, going down its whole recipe tree and picking the cheapest way.
- **Craft Helper** (`/crafthelper`): a shopping list and checklist to craft any item, from crafting table or Forge
  recipes. It takes your inventory into account, opens the bazaar with the amount copied and remembers your crafts.
- **Auction House**: undercut alerts for your BINs, `lbin` to list just under the lowest BIN, price per item, and
  warnings before selling far too cheap or buying far too expensive.

### Rare drop animations
- A full cutscene for Vanguard Corpse loot.
- Big reveals for the best Slayer and Diana drops, smaller ones for the rest, and animations for dyes.

### Experiments
- Chronomatron, Ultrasequencer and Superpairs helpers, a max clicks alert, and Superpairs clicks that don't pick up the
  item.

### Mining
- Commissions overlay, pickaxe ability cooldown, Mining Events and Actual Powder.
- Heart of the Mountain and Forest helpers, a Forge HUD and an alert when something finishes forging.
- Mineshafts: type, corpses and keys, and sharing corpses with your party.
- Glacite Tunnels route (off by default): when a commission asks you to mine something, a waypoint and a line along the
  tunnels to the closest place to mine it.

### Slayer
- Profit trackers for every slayer, including Sven tier V. New boss drops are learned from the chat and counted from
  then on.
- Sven tier V solver: highlights the Alpha Chief the boss possesses.

### Fishing, Garden and Rift
- Bite alert with a countdown, stuck bobber warning, and rare sea creature alerts.
- Garden visitor reward alerts.
- Ubik's Cube timer.

### Warp menu
- A 3D map of every island and the Rift instead of the Fast Travel menu: click an island to warp there.

### Inventory and quality of life
- Your equipment (necklace, cloak, belt and gloves) in a panel to the right of the inventory.
- Inventory buttons, item protection, slot locking and binding, rarity backgrounds and chest value.
- Scrollable tooltips, missing enchantments on Shift, museum donation status, enchant colors and dropped item glow.
- Aliases, key shortcuts and automatic chat replies.
- Tab completion and search history for `/gfs`, `/ahs`, `/bz` and `/call`, and math in signs.
- Party commands (`!warp`, `!pt`, `!coords`, `!profit` and more).
- Dark Auction timer, Chocolate Factory shortcut, Bits and many smaller tweaks.

### Customization
- Move every widget on screen with snapping to edges and other widgets.
- Theme with your own accent color, opacity and text shadow.
- Presets: save, share and import sets of settings.

## Credits

Kai is built on the work of other SkyBlock mods. See [CREDITS.md](CREDITS.md) for the code it uses and the mods that
inspired its features.

## License

[GNU LGPL 2.1](LICENSE). Files ported from other projects keep their own license, as [CREDITS.md](CREDITS.md) says.
