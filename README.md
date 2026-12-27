# SIGNALIS on Android (unofficial)

A free fan project that lets you play your own PC copy of SIGNALIS on an Android phone, with touch controls and gamepad support.

**You need the game.** The app contains no levels, pictures, music, sound or text of the game. It makes the phone version from the files of your own
Steam copy. If you do not have the game yet: [SIGNALIS on Steam](https://store.steampowered.com/app/1262350/).

SIGNALIS is made by [rose-engine](https://rose-engine.org/). This project is not made or supported by rose-engine or the game's publishers.
Please do not ask them for help with it. If rose-engine asks for it, the project is taken down.

## Download

Look under **Releases** on this page. If there is no release there, the app is not out yet. Please do not trust copies from other sites.

## What you need

- SIGNALIS for Windows from Steam, current version, without mods
- A 64-bit phone with Android 10 or newer (see [STATUS.md](STATUS.md) for tested phones)
- About 2 GB of free space: 1 GB for the copied PC files and about 1.1 GB for the converted game. You can delete the copied files afterwards.

## How to install

1. On your PC, open the game folder: in Steam, right-click SIGNALIS, **Manage**, **Browse local files**.
2. Copy the folder `SIGNALIS_Data` to your phone, into a new folder such as `Documents/SIGNALIS`. (Android does not let apps open the `Download` folder itself.)
3. Install the APK from the release and open the app.
4. Tap **Choose game folder** and choose the folder. The conversion took about a minute on a Pixel 9a. Slower phones need longer.
5. Tap **Play**.

Your PC files are only read, never changed. The app has no ads and does not use the internet.

## Updating

Install the new APK over the old one. Your saves stay. Sometimes the app must convert the game again, so keep the game on your PC.
Uninstalling the app also deletes its saves.

## Controls

![Touch layout](docs/touch-layout.png)

The buttons disappear when a gamepad is connected or used, and come back when you touch the screen. More: [docs/touch-controls.md](docs/touch-controls.md)

## Reporting a problem

Use **Issues > New issue > Bug report**. Please say which phone, which Android version and what you did just before it happened.
Do not upload game files, and do not ask for them.

## What is in this repository

| Folder | Content |
|---|---|
| `src/launcher` | The app's start screen: finds your game files, converts them, starts the game |
| `src/converter` | The converter |
| `src/touch` | On-screen controls and the switch between touch and gamepad |
| `src/editor` | Unity build script and an automatic test for the touch controls |
| `tools/shaders` | Tools that compare a shader with the compiled one in a Unity 2020.3 game you own |
| `docs` | How the controls work, and technical notes |

The code is here to read and reuse. It does not build into a game by itself: it refers to parts of the game that are not included.

## Credits

- SIGNALIS: rose-engine
- Made using FMOD Studio by Firelight Technologies Pty Ltd.
- Pathfinding: A* Pathfinding Project (free version) by Aron Granberg
- Other parts and their licences: [LICENCES-THIRD-PARTY.txt](LICENCES-THIRD-PARTY.txt), also in the app under **Credits and licences**
