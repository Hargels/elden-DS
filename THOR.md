# Dual-screen mod for Elden Native

Puts the bottom screen of the AYN Thor to use while you play Elden Ring in [Elden Native](https://github.com/0xm3trix/elden-native).

**Beta.** Made for and tried on one AYN Thor Max. Other Thor models and other dual-screen handhelds may work but have not been tried.

**No game files are included.** You need your own copy of Elden Ring Tarnished Edition 1.0.1 for Switch 2 (`.nup`). Please do not ask for one here. The PlayStation 4 edition is not supported by the second screen.

## What it does

- **Quick slots:** your spell, weapons and items as the game shows them. Tap to use, slide to pick, hold a weapon or spell to block or charge.
- **Warnings:** an item turns red at the edges on its last use and fully red when it is out. Torrent, spirit ashes and Memory of Grace are crossed out where the game does not allow them.
- **Live map** with your position, graces and your own pins.
- **Status:** HP, FP, stamina, runes and dropped runes.
- **Quests and bosses** checklists, and a notepad.
- **Stats:** frame rate, temperature and power.
- **Themes**, and optional cooling settings.
- **Pictures from your own game:** bars, item pictures and the map are read from your copy, on your device.

## Install

1. Back up your saves if you already use Elden Native.
2. Download the APK from [Releases](../../releases) and install it. It installs beside the original app as **Elden (Thor)**.
3. Add your `.nup` and let it prepare the game, as in the original app.
4. Start the game. The bottom screen appears by itself. The first start also copies the menu art out of your game, once; give it a few minutes.

To update, install the new APK over the old one. Your pins, notes and copied art stay in the `EldenThor` folder.

## Good to know

- Picking an item or spell on the bottom screen writes which slot is selected into the running game's memory. Nothing else is written. Keep a save backup all the same.
- If tapping an item does the wrong thing, try **Settings > Button that uses items in the game**.
- If an item is crossed out but should work, hold it for half a second to use it anyway.
- Do not share the `EldenThor/art` folder: it holds art from your game.

## Reporting a problem

Say which device you have, which version of the mod, and what you did. A photo of **Settings > Game data** on the bottom screen helps most, and `EldenThor/crash.txt` if it exists.

## How it was made

Made with Claude, an AI model by Anthropic, which wrote the code; tried on the device by the owner of this repository. The release APK is the original 0.30 APK with the second screen's code added, not a full build from this source.

Elden Ring belongs to FromSoftware and Bandai Namco. This project is not connected to them, to Nintendo, to AYN or to the original Elden Native project. Sources and licenses are listed under [Credits](README.md#credits).
