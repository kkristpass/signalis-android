// SIGNALIS Android port - minimal input layer for menus (Phase 6 groundwork).
// The game's CharacterAction sits on Rewired, which is still a dummy library in this port.
// This uses Unity's built-in Input instead: touch, mouse, gamepad buttons and keyboard.
using UnityEngine;

public static class PortInput
{
	static int _frame = -1;
	static bool _any, _anyPrev;
	static bool _down, _up, _held;

	static void Poll()
	{
		if (_frame == Time.frameCount) return;
		_frame = Time.frameCount;
		_anyPrev = _any;
		_any = Input.anyKey || Input.touchCount > 0;
		_held = _any;
		_down = _any && !_anyPrev;
		_up = !_any && _anyPrev;
	}

	/// <summary>Any key, button, mouse button or touch is held this frame.</summary>
	public static bool AnyInput() { Poll(); return _held; }

	/// <summary>Everything was released this frame after something was held.</summary>
	public static bool AnyInputUp() { Poll(); return _up; }

	public static bool AnyInputDown() { Poll(); return _down; }

	/// <summary>Pointer (first touch, or the mouse) state.</summary>
	public static bool PointerDown(out Vector2 pos)
	{
		if (Input.touchCount > 0)
		{
			var t = Input.GetTouch(0);
			pos = t.position;
			return t.phase == TouchPhase.Began;
		}
		pos = Input.mousePosition;
		return Input.GetMouseButtonDown(0);
	}

	public static bool PointerUp(out Vector2 pos)
	{
		if (Input.touchCount > 0)
		{
			var t = Input.GetTouch(0);
			pos = t.position;
			return t.phase == TouchPhase.Ended;
		}
		pos = Input.mousePosition;
		return Input.GetMouseButtonUp(0);
	}

	public static bool Confirm()
	{
		return Input.GetKeyDown(KeyCode.Return) || Input.GetKeyDown(KeyCode.Space) || Input.GetKeyDown(KeyCode.JoystickButton0);
	}

	public static bool Cancel()
	{
		return Input.GetKeyDown(KeyCode.Escape) || Input.GetKeyDown(KeyCode.JoystickButton1);
	}

	/// <summary>-1/0/+1 per axis from arrows, WASD, D-pad (if mapped) and left stick (legacy "Horizontal"/"Vertical").</summary>
	public static Vector2Int NavDown()
	{
		int x = 0, y = 0;
		if (Input.GetKeyDown(KeyCode.LeftArrow) || Input.GetKeyDown(KeyCode.A)) x = -1;
		if (Input.GetKeyDown(KeyCode.RightArrow) || Input.GetKeyDown(KeyCode.D)) x = 1;
		if (Input.GetKeyDown(KeyCode.UpArrow) || Input.GetKeyDown(KeyCode.W)) y = 1;
		if (Input.GetKeyDown(KeyCode.DownArrow) || Input.GetKeyDown(KeyCode.S)) y = -1;
		return new Vector2Int(x, y);
	}

	// ---- Gameplay (M2): virtual stick on the left of the screen, action taps on the right. ----
	// The touch part is PortTouch (stick, run); this adds the keyboard.
	static int _moveFrame = -1;
	static Vector2 _move, _uiMove;

	static void PollMove()
	{
		if (_moveFrame == Time.frameCount) return;
		_moveFrame = Time.frameCount;
		PortTouch.Poll();
		Vector2 touchStick = PortTouch.Move;

		// Keyboard (WASD + arrows). The gamepad sticks come from PortGamepad (the game's Rewired data), merged in
		// PortRewiredPlayer.GetAxis, so the legacy "Horizontal"/"Vertical" axes (which include joystick axes) are not read.
		// Android reports a gamepad's D-pad as the arrow KeyCodes, so with a pad connected the arrows are left out here:
		// in the game's layouts the D-pad is UIHorizontal/UIVertical/Tune (PortGamepad), not movement (P7-226).
		bool arrows = !PortGamepad.Connected;
		var pad = new Vector2(
			(Input.GetKey(KeyCode.D) || arrows && Input.GetKey(KeyCode.RightArrow) ? 1f : 0f) - (Input.GetKey(KeyCode.A) || arrows && Input.GetKey(KeyCode.LeftArrow) ? 1f : 0f),
			(Input.GetKey(KeyCode.W) || arrows && Input.GetKey(KeyCode.UpArrow) ? 1f : 0f) - (Input.GetKey(KeyCode.S) || arrows && Input.GetKey(KeyCode.DownArrow) ? 1f : 0f));
		_move = touchStick.sqrMagnitude > pad.sqrMagnitude ? touchStick : Vector2.ClampMagnitude(pad, 1f);
		_uiMove = pad == Vector2.zero ? PortTouch.UiMove : _move;
	}

	/// <summary>Movement input in screen space (x right, y up), magnitude 0..1.</summary>
	public static Vector2 Move() { PollMove(); return _move; }

	/// <summary>Same for the menu axes (UIHorizontal/UIVertical); touch limits it in the inventory.</summary>
	public static Vector2 UiMove() { PollMove(); return _uiMove; }

	/// <summary>Run: stick pushed past the ring (touch), Shift (keyboard). Gamepad Sprint comes from PortGamepad.</summary>
	public static bool Run()
	{
		PollMove();
		return PortTouch.Run || Input.GetKey(KeyCode.LeftShift);
	}

	/// <summary>Interact / open / pick up: the touch USE button, gamepad A, E/Enter/Space.</summary>
	public static bool Interact()
	{
		PollMove();
		return PortTouch.Held(2) || Input.GetKeyDown(KeyCode.E) || Input.GetKeyDown(KeyCode.Return)
			|| Input.GetKeyDown(KeyCode.Space) || Input.GetKeyDown(KeyCode.JoystickButton0);
	}

	/// <summary>
	/// Maps a screen position to world space for objects drawn by <paramref name="worldCam"/>.
	/// The game renders its cameras into the "MainScreen" render texture, which a separate camera
	/// shows on a quad, so the point is mapped screen -> quad UV -> worldCam viewport.
	/// </summary>
	public static bool ScreenToWorld(Vector2 screen, Camera worldCam, out Vector3 world)
	{
		world = Vector3.zero;
		if (!worldCam) return false;
		var rt = worldCam.targetTexture;
		if (rt == null)
		{
			world = worldCam.ScreenToWorldPoint(new Vector3(screen.x, screen.y, -worldCam.transform.position.z));
			return true;
		}
		foreach (var cam in Camera.allCameras)
		{
			if (cam.targetTexture != null) continue; // looking for the camera that draws to the display
			var ray = cam.ScreenPointToRay(screen);
			foreach (var mr in Object.FindObjectsOfType<MeshRenderer>())
			{
				var m = mr.sharedMaterial;
				if (!m || m.mainTexture != rt) continue;
				// The quad is a unit quad centered on its transform, scaled to size.
				var tr = mr.transform;
				var plane = new Plane(-tr.forward, tr.position);
				float d;
				if (!plane.Raycast(ray, out d)) continue;
				var local = tr.InverseTransformPoint(ray.GetPoint(d));
				var uv = new Vector2(local.x + 0.5f, local.y + 0.5f);
				if (uv.x < 0 || uv.x > 1 || uv.y < 0 || uv.y > 1) return false;
				var p = worldCam.ViewportToWorldPoint(new Vector3(uv.x, uv.y, Mathf.Abs(worldCam.transform.position.z)));
				world = p;
				return true;
			}
		}
		return false;
	}
}
