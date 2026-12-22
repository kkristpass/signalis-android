# SIGNALIS on Android (unofficial)

A fan project that tries to get the PC version of SIGNALIS running on Android phones, with touch controls and gamepad support.

> **There is no download yet.** The playable build contains the game's own code, so it will only be shared if the developer agrees.
> This repository has no game files, no game code and no game art.

This project is not made, approved or supported by rose-engine or the game's publishers. SIGNALIS belongs to its owners.
If you like the game, please buy it.

## Status

In development. It runs on one phone, a Google Pixel 9a. Details: [STATUS.md](STATUS.md)

| Part | State |
|---|---|
| Starts, menus, levels, saving | Runs, still being tested |
| Touch controls | Written, being tested on the phone |
| Gamepad | Works (tested with an Xbox Wireless Controller) |
| Steam PC saves | The files are compatible, loading late saves is being tested |
| Other phones | Not tested |

## Touch controls

![Touch layout](docs/touch-layout.png)

The buttons disappear when a gamepad is connected or used, and come back when you touch the screen. More: [docs/touch-controls.md](docs/touch-controls.md)

## The plan for a release

The idea is an app without any game files. You would copy the game data from your own Steam version to the phone, choose the folder, and
the app would convert it and start the game. This is a plan: it does not exist yet, and it needs the developer's permission.

## What is in this repository

| Folder | Content |
|---|---|
| `src/touch` | On-screen controls and the switch between touch and gamepad |
| `src/editor` | Unity build script and an automatic test for the touch controls |
| `tools/shaders` | Tools that compare a shader with the compiled one in a Unity 2020.3 game you own |
| `docs` | How the controls work, and technical notes |

The code is here to read and reuse. It does not build into a game by itself: it refers to parts of the game that are not included.

## Reporting a problem

Use **Issues > New issue > Bug report**. Please say which phone, which Android version and what you did just before it happened.
Do not upload game files, and do not ask for them.
