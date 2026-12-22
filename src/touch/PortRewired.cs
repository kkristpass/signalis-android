// SIGNALIS Android port - stands in for the Rewired Player that CharacterAction reads (Rewired is a dummy library in
// this port). Answers GetButtonDown/GetButton/GetButtonUp/GetAxis for the game's Rewired action ids (taken from the
// Rewired Input Manager data in GameObject/UI.prefab) from touch, gamepad and keyboard via Unity's Input.
// This is a platform adaptation, not original game code. Touch and keyboard bindings are the port's own layout:
//   0 Move Horizontal / 1 Move Vertical  - left-half virtual stick, WASD/arrows (PortInput.Move)
//   2 Use, 3 Confirm                     - USE/OK button or a tap (PortTouch), E/Enter/Space
//   4 Cancel                             - BACK/SKIP button (hold = skip cutscene), Escape (Android back)
//   7 Sprint                             - stick pushed past its ring, Shift (PortInput.Run)
//   8 Pause                              - PAUSE button, Escape
//   11 UIHorizontal / 12 UIVertical      - same sources as Move
//   27 / 28 Peek (aim stick), 22 Tune and all other actions - on-screen controls (PortTouch)
// A gamepad binds every action the game binds, from the game's own Rewired joystick maps and controller definitions
// (PortGamepad + generated PortGamepadData; layout chosen by LayoutSwitcher.c). Values merge Rewired-style: the
// largest absolute axis value wins, a button is held if any source holds it.
// Last active controller: PortTouch.source. Touch counts as a joystick in gameplay and as the mouse elsewhere (so the
// menus use the original mouse cursor, FakeCursor2 + MenuMouse, which Unity feeds from the first touch).
using UnityEngine;

public class PortRewiredPlayer
{
	public enum ControllerType
	{
		Keyboard = 0,
		Mouse = 1,
		Joystick = 2
	}

	private const int ActionCount = 32;
	private readonly bool[] held = new bool[ActionCount];
	private readonly bool[] prev = new bool[ActionCount];
	private int frame = -1;
	private ControllerType lastType = ControllerType.Mouse; // a phone starts on touch

	public static PortRewiredPlayer Instance = new PortRewiredPlayer();

	public ControllerType LastActiveControllerType
	{
		get { Poll(); return lastType; }
	}

	private void Poll()
	{
		if (frame == Time.frameCount) return;
		frame = Time.frameCount;
		PortHud.Ensure();
		// Every action is rebuilt from scratch each frame (P7-231). Before, only the touch/keyboard actions were
		// reassigned and the gamepad loop below only ever set true, so an action bound to the pad alone (Inventory,
		// Attack, Reload, tabs, Map, ...) stayed held forever after its first press.
		for (int i = 0; i < ActionCount; i++) { prev[i] = held[i]; held[i] = false; }

		PortTouch.Poll();
		bool kUse = Input.GetKey(KeyCode.E) || Input.GetKey(KeyCode.Return) || Input.GetKey(KeyCode.Space);
		bool kCancel = Input.GetKey(KeyCode.Escape);
		held[2] = kUse;
		held[3] = kUse;
		held[4] = kCancel;
		held[7] = PortInput.Run();
		held[8] = kCancel;
		for (int i = 0; i < ActionCount; i++)
		{
			if (PortGamepad.GetButton(i) || PortTouch.Held(i)) held[i] = true;
		}

		switch (PortTouch.source)
		{
			case PortTouch.Source.Pad: lastType = ControllerType.Joystick; break;
			case PortTouch.Source.Keyboard: lastType = ControllerType.Keyboard; break;
			// Touch: two virtual sticks in gameplay, elsewhere the mouse (Unity feeds it from the first touch).
			default: lastType = PortTouch.TwoStick ? ControllerType.Joystick : ControllerType.Mouse; break;
		}
	}

	public bool GetButton(int action)
	{
		Poll();
		return action >= 0 && action < ActionCount && held[action];
	}

	public bool GetButtonDown(int action)
	{
		Poll();
		return action >= 0 && action < ActionCount && held[action] && !prev[action];
	}

	public bool GetButtonUp(int action)
	{
		Poll();
		return action >= 0 && action < ActionCount && !held[action] && prev[action];
	}

	public float GetAxis(int action)
	{
		float v;
		switch (action)
		{
			case 0:
				v = PortInput.Move().x;
				break;
			case 1:
				v = PortInput.Move().y;
				break;
			case 11:
				v = PortInput.UiMove().x;
				break;
			case 12:
				v = PortInput.UiMove().y;
				break;
			case 27:
				v = PortTouch.Peek.x;
				break;
			case 28:
				v = PortTouch.Peek.y;
				break;
			case PortTouch.ActionTune:
				v = PortTouch.Tune;
				break;
			default:
				v = 0f;
				break;
		}
		float pad = PortGamepad.GetAxis(action);
		return (Mathf.Abs(pad) > Mathf.Abs(v)) ? pad : v;
	}

	// Rewired Player.SetVibration / GetVibration(motorIndex): the motor levels the game has set. The port
	// drives no motors, so this only records the level and reads it back (DS5Handler.rumbleCopy reads motors 0 and 1).
	// The duration overload (Rumble.rumbleAllMotors/rumbleMotor) stops the motor after `duration` seconds, as Rewired does.
	private readonly float[] vibration = new float[2];
	private readonly float[] vibrationStop = new float[2];

	public void SetVibration(int motorIndex, float motorLevel)
	{
		if (motorIndex >= 0 && motorIndex < vibration.Length)
		{
			vibration[motorIndex] = Mathf.Clamp01(motorLevel);
			vibrationStop[motorIndex] = float.PositiveInfinity;
		}
	}

	public void SetVibration(int motorIndex, float motorLevel, float duration)
	{
		if (motorIndex >= 0 && motorIndex < vibration.Length)
		{
			vibration[motorIndex] = Mathf.Clamp01(motorLevel);
			vibrationStop[motorIndex] = (duration > 0f) ? (Time.unscaledTime + duration) : float.PositiveInfinity;
		}
	}

	public float GetVibration(int motorIndex)
	{
		if (motorIndex < 0 || motorIndex >= vibration.Length)
		{
			return 0f;
		}
		return (Time.unscaledTime < vibrationStop[motorIndex]) ? vibration[motorIndex] : 0f;
	}

	// Rewired Player.controllers (DebugInputDisplay reads the joystick/mouse/keyboard helpers through it). Rewired is
	// a dummy library in the port, so this hands back whatever the dummy ReInput gives for player 0 (null).
	public Rewired.Player.ControllerHelper controllers
	{
		get
		{
			Rewired.Player p = (Rewired.ReInput.players != null) ? Rewired.ReInput.players.GetPlayer(0) : null;
			return (p != null) ? p.controllers : null;
		}
	}

	public static bool AnyButton()
	{
		return PortInput.AnyInput();
	}

	public static bool AnyButtonUp()
	{
		return PortInput.AnyInputUp();
	}
}
