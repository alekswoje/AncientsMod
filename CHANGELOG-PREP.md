# Changelog Prep — Next Release

> **Working file.** Player-facing changes accumulate here between mod releases. The CI on the next `v*` tag reads this file, uses it as the GitHub release notes for the auto-published release, then resets this file to the empty template.
>
> **Format.** Append bullets under the relevant section heading. One short, player-facing sentence per bullet, optionally with `**bold**` for emphasis. Sub-headings with `### ` are fine inside any section.
>
> **Skip.** Internal refactors, dev-only fixes, CI tweaks, log additions, and any change a player won't see → don't log. If unsure, log it (easier to prune than recover).
>
> **What counts as player-facing for the mod:** new HUDs/widgets, render tweaks the player sees, new keybinds, new screens, new client commands, changes to feature toggles, changes to peaceful-PvP / peaceful-mining behavior, tooltip changes, anything visible in the GUI editor or settings screen.

## HUDs

## Rendering & Visuals

## UI & Screens

- The **Hunter tree** screen only draws what is on screen, so a big tree no longer lags when you pan or zoom.
- New **Hunter tree** icons: notables show what they do (a flame for Ignite, a blood drop for Bleed, a shield for Armour and so on), and damage over time nodes get their own icon.
- The **mining tree** left column shows your mining and ascendancy points on every page, with a gold count when points are waiting.
- Your **ascendancy class** has its own card with a pip per point. The other classes are a row of crests you can click to preview, and a preview says where your points are.
- Your own class page lists every node you took, with its text, beside the tree.
- The **PV terminal** and **cell terminal** inventory works like a normal Minecraft inventory: right click places one, drag spreads a stack (or one per slot with right click), double click collects, number keys and the offhand key swap, Q throws, and clicking outside the window drops what you hold.
- Left clicking an item in the **PV terminal** or **cell terminal** now picks up a full stack, the way a chest slot does. Right click still takes half.

## Input & Keybinds
- Holding right click (or left click) through a teleport into another world, like a Keyring auto-restart, keeps it held, so a wand keeps casting without letting go and pressing again.

## Networking & Server Integration

## Updates & Installation

## Quality of Life
