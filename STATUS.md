# Status

Last updated: 2026-12-27

## Tested phones

| Phone | Android | GPU | Result |
|---|---|---|---|
| Google Pixel 9a | 17 | Mali-G715 (Vulkan) | Converts and runs. Only short tests so far |

## Seen working on the phone

App 0.2.1 was seen starting and playing the opening. The other points were seen in older test versions. App 0.2.2 has not been started on a phone yet.

- Converting the PC files, and starting the converted game
- Start, title, menus, loading a save
- Walking, doors, inventory, map, notes, pause, the pattern lock puzzle
- Sound and music
- Xbox Wireless Controller

## Checked on a PC, not yet on a phone

- Enemies find their way in all ten levels that have them, after the pathfinding library was replaced
- 0.2.2: footsteps and position sounds that did not react in some areas, two picture effects, and light and picture settings now the same as in the PC game. These settings may be slower on some phones.
- Clear messages for wrong, missing or damaged game files

## Known gaps

- Converting while another app is open is built in, but not tried on a phone yet.
- The screen for changing buttons does not work. The default buttons do.
- Some marks on walls and floors (193 decals) are not shown.
- Steam features (achievements, cloud saves) are off.
- Most of the later levels have not been played on a phone.
- Snapdragon and Exynos phones have not been tried.
