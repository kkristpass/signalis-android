# Touch controls

## In the game

| Action | How |
|---|---|
| Move | Drag on the left half of the screen |
| Run | Push the stick past its ring |
| Aim | Tap **AIM** once to start, again to stop. Drag on the right side to point |
| Shoot | **FIRE**. Drag from it to steer while shooting |
| Use, open, pick up | **USE** |
| Other | **RELOAD**, **TOOL**, **BAG**, **MAP**, **PAUSE**, and **RADIO** once you have it |

## Other screens

| Screen | How |
|---|---|
| Menus | Slide to move the cursor, tap to press |
| Puzzles | Slide to move the cursor, tap to press. Keep still on the right half to hold |
| Bag | Drag left or right to pick, **OK**, **BACK**, **CLOSE**. **MAP** and **RADIO** change the screen |
| Map | Drag anywhere. **BACK** centres it, then closes it |
| Cutscenes | **SKIP** shows for a few seconds after a touch. Hold it |

## Touch and gamepad

- Connecting or using a gamepad hides the buttons.
- Touching the screen or disconnecting the gamepad shows them again.
- In the game, the touch that brings the buttons back does not press one.

## In the code

`PortTouch.Step()` takes finger positions and the state of the game as plain data, so it can be tested without a phone.
`PortTouchTest.Run` plays about 200 checks with simulated fingers in the Unity editor.
