# Status

Last updated: 2026-12-28

## Tested phones

| Phone | Android | GPU | Result |
|---|---|---|---|
| Google Pixel 9a | 17 | Mali-G715 (Vulkan) | Converts and runs. Only short tests so far |

## Seen working on the phone

App 0.3.1 was seen starting and playing the first part of the game. Converting the files was last seen with 0.2.4, which makes the same game data. Some of the other points were seen in older test versions only.

- Converting the PC files, and starting the converted game
- Start, title, menus, loading a save
- Walking, doors, inventory, map, notes, pause, the pattern lock puzzle
- 0.2.4: skipping the snow cutscene goes on to the storm, and the buttons of the cryo pod panel look smooth
- 0.3.0: both graphics drivers (Vulkan and OpenGL ES), resolution, FPS limit and display, potato mode, save export, problem report
- 0.3.1: own touch buttons and own gamepad buttons, and drawing on its own thread (80 instead of 60 FPS in one room)
- Sound and music
- Xbox Wireless Controller

## Checked on a PC, not yet on a phone

- Enemies find their way in all ten levels that have them, after the pathfinding library was replaced
- 0.2.2: footsteps and position sounds that did not react in some areas, two picture effects, and light and picture settings now the same as in the PC game. These settings may be slower on some phones.
- 0.3.0: importing saves, damaged save and driver files
- Clear messages for wrong, missing or damaged game files

## Known gaps

- The game crashes when the first room loads on a OnePlus Nord CE5 (Mali-G615, version 0.2.4). The cause is not known yet.
- Your own Turnip driver on Snapdragon phones: the option is there, but nobody has tested it with a real driver.
- Converting while another app is open is built in, but not tried on a phone yet.
- Your own gamepad buttons count while you play. Menus always use the normal ones.
- Some marks on walls and floors (193 decals) are not shown.
- Steam features (achievements, cloud saves) are off.
- Most of the later levels have not been played on a phone.
- Snapdragon and Exynos phones have not been tried.
