# Changelog Prep — Next Release

> **Working file.** Player-facing changes accumulate here between mod releases. The CI on the next `v*` tag reads this file, uses it as the GitHub release notes for the auto-published release, then resets this file to the empty template.
>
> **Format.** Append bullets under the relevant section heading. One short, player-facing sentence per bullet, optionally with `**bold**` for emphasis. Sub-headings with `### ` are fine inside any section.
>
> **Skip.** Internal refactors, dev-only fixes, CI tweaks, log additions, and any change a player won't see → don't log. If unsure, log it (easier to prune than recover).
>
> **What counts as player-facing for the mod:** new HUDs/widgets, render tweaks the player sees, new keybinds, new screens, new client commands, changes to feature toggles, changes to peaceful-PvP / peaceful-mining behavior, tooltip changes, anything visible in the GUI editor or settings screen.

## HUDs

- New **Minimap**: a painted Christmas map of the world around you, preloaded by the server so there is nothing to explore. Mines show their ore and NPCs an icon of what they do, with name tags; it also shows live events, your gang anywhere in the world, players near you, N/E/S/W and your coordinates. Underground and in Calcite Caverns it shows a slice at your height. In an Expedition the same minimap shows the Expedition map, so there is one minimap setting. Turn it on or off with **M** and move or resize it in the HUD editor.

## Rendering & Visuals

- The mod's screens and settings are dressed for **Christmas**: pine green panels with a gold frame, crimson buttons, snowball switches, snow drifts with icicles along the top of each menu, and light snowfall behind menus. HUDs get a quieter pine and gold look so they don't distract while you play.

## UI & Screens

- New **World Map** on **J**: drag to move, scroll to zoom, click anywhere (or on a mine, warp or NPC) to set a waypoint, right click to clear it. Your waypoint shows as a gold beam in the world and an arrow with the distance on the minimap.

- The **Hunter tree** screen only draws what is on screen, so a big tree no longer lags when you pan or zoom.
- New **Hunter tree** icons: notables show what they do (a flame for Ignite, a blood drop for Bleed, a shield for Armour and so on), and damage over time nodes get their own icon.

## Input & Keybinds
- Holding right click (or left click) through a teleport into another world, like a Keyring auto-restart, keeps it held, so a wand keeps casting without letting go and pressing again.

## Networking & Server Integration

## Updates & Installation

## Quality of Life
