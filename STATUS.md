# Status

Last updated: 2027-01-01

## Tested phones

| Phone | Android | GPU | Result |
|---|---|---|---|
| Google Pixel 9a | 17 | Mali-G715 (Vulkan) | Converts and runs. Only short tests so far |
| OnePlus CPH2719 (Nord CE5) | 16 | Mali-G615 (driver r44) | Player report, 0.3.3: runs well with OpenGL ES. Vulkan crashes in the graphics driver; since 0.3.4 the app then switches to OpenGL ES by itself |
| Samsung Galaxy M55 5G | 16 | not known | Player report, 0.3.4: runs fine, no stutter |

## Seen working on the phone

App 0.3.11 was seen playing in one level (Reeducation). Converting the files was last seen with 0.2.4, which makes the same game data. Some of the other points were seen in older test versions only.

- Converting the PC files, and starting the converted game
- Start, title, menus, loading a save
- Walking, doors, inventory, map, notes, pause, the pattern lock puzzle
- 0.2.4: skipping the snow cutscene goes on to the storm, and the buttons of the cryo pod panel look smooth
- 0.3.0: both graphics drivers (Vulkan and OpenGL ES), resolution, FPS limit and display, potato mode, save export, problem report
- 0.3.1: own touch buttons and own gamepad buttons, and drawing on its own thread (80 instead of 60 FPS in one room)
- 0.3.2: dying and going back to the menu (before, the game got stuck on the blue screen), and the effect around enemies, which is now drawn only when it can be seen
- 0.3.3: the replacement picture format for phones that stay black with OpenGL ES, confirmed on a OnePlus CPH2719
- 0.3.4: the flashlight with less work for the same light
- 0.3.5: ultrawide, auto aim and skip intro
- 0.3.11: first person and shoulder camera with touch controls, and changing the camera while the game is open
- Sound and music
- Xbox Wireless Controller

## Checked on a PC, not yet on a phone

- Enemies find their way in all ten levels that have them, after the pathfinding library was replaced
- 0.2.2: footsteps and position sounds that did not react in some areas, two picture effects, and light and picture settings now the same as in the PC game. These settings may be slower on some phones.
- 0.3.0: importing saves, damaged save and driver files
- 0.3.2: the result screens in the Residential, Rotfront and Labyrinth levels and at the end. They had the same mistake as the death screen
- 0.3.4: switching to OpenGL ES after a crash in the Vulkan driver, with the crash report of a player
- 0.3.4: all 16 levels opened by a test: 217 rooms, about 970 objects, 54 cutscenes. No fights, puzzles or bosses
- 0.3.5: ultrawide in all 16 levels, only in the picture size of the Pixel 9a. Auto aim with the pistol in seven levels, no bosses
- 0.3.11: the new cameras in 16 levels, only looked at; walking, doors and aiming in a few of them. The door signs of all 16 levels hang on their doors
- 0.3.11: Steam sign-in, storing achievements, play time, and the achievements export for the PC. Tried against the real Steam servers, but not with a real account
- Clear messages for wrong, missing or damaged game files

## Known gaps

- Vulkan crashes when the first room loads on a OnePlus Nord CE5 (Mali-G615, driver r44). One of the shaders crashes the graphics driver of the phone; which one is not known yet. Since 0.3.4 the app switches to OpenGL ES after such a crash, and the game runs there.
- Your own Turnip driver on Snapdragon phones: the option is there, but nobody has tested it with a real driver.
- Converting while another app is open is built in, but not tried on a phone yet.
- Your own gamepad buttons count while you play. Menus always use the normal ones.
- Some marks on walls and floors (193 decals) are not shown.
- Steam cloud saves do not work. Achievements and play time need a sign-in in the app and are experimental.
- First person and shoulder camera: no ceilings, some walls are missing (black), outdoor places are very dark. Not tried with a real gamepad yet.
- Most of the later levels have not been played on a phone.
- Few phones have been tried so far.
