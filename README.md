<p align="center"><img src="docs/banner.svg" alt="SIGNALIS on Android, unofficial fan port" width="100%"></p>

<p align="center">
  <a href="https://github.com/kkristpass/signalis-android/releases/latest"><img alt="Latest version" src="https://img.shields.io/github/v/release/kkristpass/signalis-android?label=version&color=e5262b"></a>
  <img alt="Needs SIGNALIS 1.2.2 from Steam" src="https://img.shields.io/badge/needs-Steam%20version%201.2.2-2b2f36">
  <img alt="Android 10 or newer" src="https://img.shields.io/badge/Android-10%20or%20newer-2b2f36">
  <img alt="64-bit phones" src="https://img.shields.io/badge/phone-64--bit-2b2f36">
  <img alt="Free, no ads" src="https://img.shields.io/badge/free-no%20ads-2b2f36">
</p>

<h3 align="center">Play your own PC copy of SIGNALIS on your Android phone</h3>

<p align="center">
  <a href="https://github.com/kkristpass/signalis-android/releases/latest"><b>⬇ Download the app</b></a> &nbsp;·&nbsp;
  <a href="#install">Install</a> &nbsp;·&nbsp;
  <a href="STATUS.md">What works</a> &nbsp;·&nbsp;
  <a href="https://github.com/kkristpass/signalis-android/issues/new/choose">Report a problem</a>
</p>

> [!IMPORTANT]
> **You need the game.** The app contains no levels, pictures, music, sound or text of SIGNALIS. It makes the phone version from the files of your own Steam copy. No copy yet? [Get SIGNALIS on Steam](https://store.steampowered.com/app/1262350/).

## Features

- **Runs directly on the phone**, without an emulator
- **Touch controls** made for the game, menus and puzzles. Move, resize and hide the buttons as you like
- **Gamepad support:** connect one and the touch buttons disappear. You can choose your own buttons
- **Mods** you can switch on in the app: first person or over-the-shoulder camera, ultrawide, auto aim, skip intro
- **Achievements:** see them in the app, export them for the PC, or sign in to Steam and the app stores them there (experimental)
- **Settings for your phone:** resolution, 30 or 60 FPS limit, potato mode for weak phones, FPS display
- **Graphics driver choice:** Vulkan or OpenGL ES. On Snapdragon phones also your own Turnip driver (experimental)
- **Save games:** export and import them, also from the PC version
- **Quick setup:** choose your game folder and the app converts it. This took about a minute on a Pixel 9a
- **Private:** no ads, no tracking. The app uses the internet only to talk to Steam, for achievements and play time. Your PC files are only read, never changed

## What you need

- **Game:** SIGNALIS for Windows from Steam, **version 1.2.2 (Steam build 20243420)**, without mods. This is the version Steam installs now (checked December 2026)
- **Phone:** 64-bit, Android 10 or newer
- **Free space:** about 2 GB. The copied PC files need 1 GB and the converted game about 1.1 GB

So far the app is tested on **one phone, a Google Pixel 9a**. Other phones may work. Please [tell us](https://github.com/kkristpass/signalis-android/issues/new/choose) how it runs on yours.

## Install

1. **Find the game on your PC.** In Steam, right-click SIGNALIS, then **Manage** and **Browse local files**.
2. **Copy the folder `SIGNALIS_Data`** to your phone, into a new folder such as `Documents/SIGNALIS`. Android does not let apps open the `Download` folder itself.
3. **Install the APK** from the [latest release](https://github.com/kkristpass/signalis-android/releases/latest) and open the app.
4. Tap **Choose game folder**, choose that folder and wait for the conversion.
5. Tap **Play**.

You can delete the copied PC files afterwards. Some updates need them again.

> [!WARNING]
> **To update, install the new APK over the old one.** Uninstalling the app deletes your saves. **Save games** and **Export saves** in the app make a backup.

## Controls

![Touch layout](docs/touch-layout.png)

Drag on the left half to walk, and tap **USE** to open doors and pick things up. Touching the screen brings the buttons back when a gamepad has hidden them. [All touch controls](docs/touch-controls.md)

To change the touch buttons or the gamepad buttons, open **Mobile settings** on the start page of the app.

## Common questions

<details>
<summary><b>The app does not accept my game folder</b></summary><br>

Copy the whole `SIGNALIS_Data` folder, and do not put it directly into `Download`. The game must have no mods.
</details>

<details>
<summary><b>How do I check my game version?</b></summary><br>

In Steam, right-click SIGNALIS, then **Properties** and **Updates**. The build ID must be **20243420**. The game's main menu also shows **1.2.2**.

Older or newer builds, and copies from other shops or consoles, do not work: the app checks the files and says so. If Steam updates the game one day, this app needs an update too.
</details>

<details>
<summary><b>The game is slow, crashes or looks wrong</b></summary><br>

Open **Mobile settings** on the start page of the app. The settings count from the next start of the game.

- **Slow:** choose 720p or 360p, and potato mode if that is not enough.
- **Crashes or looks wrong:** choose **OpenGL ES** as graphics driver.
- **It crashed:** start the game once more with the same settings before you make a report. That start looks for the cause and writes it down.
- **Still not good:** tap **Report a problem** on the start page. It saves a file with the technical log and opens the bug form. Attach the file there.
</details>

<details>
<summary><b>Why are there black bars at the sides?</b></summary><br>

The game has a 16:9 picture and most phones are wider. To fill the sides, tap **Mods** on the start page of the app and turn on **Ultrawide**. Rooms, close-up views and the main menu then show more at the sides. Cutscenes and the inventory stay 16:9, because they were made for that shape.
</details>

<details>
<summary><b>Can I use my Steam saves and achievements?</b></summary><br>

Saves: yes. Zip the folder `save`, which is inside `SIGNALIS_Data`, copy the zip to your phone, and tap **Save games** and **Import saves** in the app. Your saves on the phone are replaced, but you can undo that.

Achievements: tap **Achievements** on the start page. You see them without signing in. If you sign in to Steam there, the app stores new achievements on Steam and can count your play time. Your password goes only to Steam and is not saved. This is new and hardly tested. You can also export your achievements for the PC game instead.

Steam cloud saves do not work.
</details>

<details>
<summary><b>How does the first person camera work?</b></summary><br>

Tap **Mods** on the start page and choose **First person** or **Shoulder** at **Camera**. The left side of the screen walks, the right side looks around. On a gamepad, the right stick looks around. The game was made for the view from above, so rooms have no ceiling, some walls are missing and outdoor places are very dark. Cutscenes and puzzles stay as they are.
</details>

<details>
<summary><b>Something looks wrong or crashes</b></summary><br>

First look at the known gaps in [STATUS.md](STATUS.md). If it is not there, tap **Report a problem** in the app, or open a [bug report](https://github.com/kkristpass/signalis-android/issues/new/choose) and say which phone, which Android version and what you did just before. Please do not upload game files, and do not ask for them.
</details>

## For developers

| Folder | Content |
|---|---|
| `src/launcher` | The app's start screen: finds your game files, converts them, starts the game. Also the Steam sign-in and achievements (`SteamLink.java`, `SteamAccount.java`) |
| `src/converter` | The converter |
| `src/driver` | Loads the player's own Vulkan driver, with [libadrenotools](https://github.com/bylaws/libadrenotools) |
| `src/touch` | Touch and gamepad controls, the switch between them, the camera mod, the mobile settings, and fixes for speed and for single phones |
| `src/editor` | Unity build script and automatic tests for the touch controls and the mobile settings |
| `tools/shaders` | Tools that compare a shader with the compiled one in a Unity 2020.3 game you own |
| `docs` | How the controls work, and [technical notes](docs/technical-notes.md) |

The code is here to read and reuse. It does not build into a game by itself: it refers to parts of the game that are not included.

## Licence

The code and documents in this repository are under the [MIT License](LICENSE): you may use, change and share them if you keep the licence text.

The MIT License does **not** cover:

- SIGNALIS itself: its name, story, pictures, music, sound and program code belong to their owners
- the finished app (APK) as a whole: it also contains program parts of the game and of other companies
- work by others, which keeps its own licence: see [LICENCES-THIRD-PARTY.txt](LICENCES-THIRD-PARTY.txt)

## Credits

- SIGNALIS: [rose-engine](https://rose-engine.org/)
- Made using FMOD Studio by Firelight Technologies Pty Ltd.
- Camera mod: own code, idea from the [Camera Perspective Change Mod](https://www.nexusmods.com/signalis/mods/7) by Cristiferbeast
- Pathfinding: A* Pathfinding Project (free version) by Aron Granberg
- Other parts and their licences: [LICENCES-THIRD-PARTY.txt](LICENCES-THIRD-PARTY.txt), also in the app under **Credits and licences**

---

This is a free fan project. It is not made or supported by rose-engine or the game's publishers, so please do not ask them for help with it. If rose-engine asks for it, the project is taken down.
Please do not trust copies of the app from other sites.
