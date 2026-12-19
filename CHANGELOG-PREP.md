# Changelog Prep — Next Release

> **Working file.** Player-facing changes accumulate here between mod releases. The CI on the next `v*` tag reads this file, uses it as the GitHub release notes for the auto-published release, then resets this file to the empty template.
>
> **Format.** Append bullets under the relevant section heading. One short, player-facing sentence per bullet, optionally with `**bold**` for emphasis. Sub-headings with `### ` are fine inside any section.
>
> **Skip.** Internal refactors, dev-only fixes, CI tweaks, log additions, and any change a player won't see → don't log. If unsure, log it (easier to prune than recover).
>
> **What counts as player-facing for the mod:** new HUDs/widgets, render tweaks the player sees, new keybinds, new screens, new client commands, changes to feature toggles, changes to peaceful-PvP / peaceful-mining behavior, tooltip changes, anything visible in the GUI editor or settings screen.

## HUDs
- The **minimap** and the full-screen map have a cleaner look: clear block colours, white snow, shaded hills and flat blue water. The minimap has a plain ring, a blue arrow for you and sharper name tags.

- New **Minimap**: a painted Christmas map of the world around you, preloaded by the server so there is nothing to explore. Mines show their ore and NPCs an icon of what they do, with name tags; it also shows live events, your gang anywhere in the world, players near you, N/E/S/W and your coordinates. Underground and in Calcite Caverns it shows a slice at your height. In an Expedition the same minimap shows the Expedition map, so there is one minimap setting. Turn it on or off with **M** and move or resize it in the HUD editor. In the Boss Hub and boss arenas it zooms in close, and so does the J map there.

- The jewel sockets beside your inventory and next to your hotbar show every socket you have opened, including a socket granted by gear. Locked sockets are no longer shown, and the sockets next to your hotbar show even when nothing is socketed.

## Rendering & Visuals

- The mod's screens and settings are dressed for **Christmas**: pine green panels with a gold frame, crimson buttons, snowball switches, snow drifts with icicles along the top of each menu, and light snowfall behind menus. HUDs get a quieter pine and gold look so they don't distract while you play.

## UI & Screens

- New **World Map** on **J**: drag to move, scroll to zoom, click anywhere (or on a mine, warp or NPC) to set a waypoint, right click to clear it. Your waypoint shows as a gold beam in the world and an arrow with the distance on the minimap.

- The **Hunter tree** screen only draws what is on screen, so a big tree no longer lags when you pan or zoom.
- New **Hunter tree** icons: notables show what they do (a flame for Ignite, a blood drop for Bleed, a shield for Armour and so on), and damage over time nodes get their own icon.
- The **mining tree** left column shows your mining and ascendancy points on every page, with a gold count when points are waiting.
- Your **ascendancy class** has its own card with a pip per point. The other classes are a row of crests you can click to preview, and a preview says where your points are.
- Your own class page lists every node you took, with its text, beside the tree.
- Locked nodes and links on the **mining tree** and **Hunter tree** are drawn lighter, so the whole tree stands out against the night sky instead of fading into it.
- Every wheel on the **mining tree** has a faint picture behind it of what its nodes give (a lightning bolt for energy, a gem for jewels, a book for XP), so you can find what you want at a glance.
- The **PV terminal** and **cell terminal** inventory works like a normal Minecraft inventory: right click places one, drag spreads a stack (or one per slot with right click), double click collects, number keys and the offhand key swap, Q throws, and clicking outside the window drops what you hold.
- Left clicking an item in the **PV terminal** or **cell terminal** now picks up a full stack, the way a chest slot does. Right click still takes half.
- The **jewel sockets** beside your inventory and the jewel HUD put locked sockets at the bottom, and an inactive jewel (for example after taking off Plouton's Girdle) is tinted red.
- Holding **Alt** over a jewel or rolled item now shows where each roll sits in its range, after the range: red is a low roll, yellow middling, green high, gold near the top.
- Fixed the numbers missing from some grey item lines, such as "deal% less Damage" on Glowering Helm in /trims, when Alt was not held.
- Carrying an item you drag onto other items (an orb, a Truing Stone, Hecatomb Knucklebones, a book) no longer hides the tooltip of the item under your cursor, so you can read the jewel or gear before you use it.

## Input & Keybinds
- Holding right click (or left click) through a teleport into another world, like a Keyring auto-restart, keeps it held, so a wand keeps casting without letting go and pressing again.

## Networking & Server Integration

## Updates & Installation

## Quality of Life
