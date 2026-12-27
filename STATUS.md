# Status

Last updated: 2026-12-27

## Tested phones

| Phone | Android | GPU | Result |
|---|---|---|---|
| Google Pixel 9a | 17 | Mali-G715 (Vulkan) | Converts and runs. Only short tests so far |

## Seen working on the phone

The game itself was seen running in an older test version of the app.

- Converting the PC files, and starting the converted game
- Start, title, menus, loading a save
- Walking, doors, inventory, map, notes, pause, the pattern lock puzzle
- Sound and music
- Xbox Wireless Controller

## Checked on a PC, not yet on a phone

- Enemies find their way in all ten levels that have them, after the pathfinding library was replaced
- Clear messages for wrong, missing or damaged game files

## Known gaps

- App 0.2.0 converted the files on the phone, but the game crashed at start. 0.2.1 fixes the cause we found. It has not been started on a phone yet.
- Converting while another app is open is built in, but not tried on a phone yet.
- The screen for changing buttons does not work. The default buttons do.
- Some marks on walls and floors (193 decals) are not shown.
- Steam features (achievements, cloud saves) are off.
- Most of the later levels have not been played on a phone.
- Snapdragon and Exynos phones have not been tried.
