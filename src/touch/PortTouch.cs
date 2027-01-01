// SIGNALIS Android port - on-screen touch controls (platform adaptation, not original game code).
// PortRewiredPlayer merges these buttons and sticks into the game's Rewired actions; PortHud draws them.
//  - Shown while touch is the input in use. Connecting or using a gamepad (or a keyboard key) hides them, touching the
//    screen or disconnecting the pad brings them back. In gameplay the touch that brings them back presses no button.
//  - Gameplay: left half = move stick (past the ring = run), a drag on the free right side (or from FIRE) = aim stick.
//    AIM stays on after one tap (off with the next), so the same thumb can then steer and fire.
//  - Gameplay reports a joystick to the game: with the mouse type Elster would aim at the last touched point.
//    Menus, event screens and dialogues keep the mouse type, so tapping on things works as before.
//  - With the mod "Camera" (PortView) the right side turns the view by as much as the finger moves, like in other games
//    on a phone; also a finger that began on FIRE, AIM or USE. No stick ring there.
//  - Menus with the mouse cursor (Mode.Pointer, wherever MenuMouse runs): a finger moves the cursor and highlights, only
//    a tap without dragging presses, when it is lifted. The game needs the cursor on an entry some frames before the
//    click (hovering selects the save slot), and a press on touch-down would hit the entry under the old position.
//  - Event screens: a tap presses when lifted, a finger kept still holds Use, a drag only moves the cursor.
//  - Map: dragging anywhere scrolls it; buttons change the inventory screen, the stick only picks items.
//  - Other screens: a touch on the free right side is Use/Confirm, two fingers there are Cancel.
// Step() takes plain data and no Unity input, so PortTouchTest can drive it in the editor.
using System.Collections.Generic;
using UnityEngine;

public static class PortTouch
{
	public enum Mode { Menu, Play, Aiming, Foto, Walk, Inventory, Event, Dialogue, Book, Cutscene, Pointer }
	public enum Source { Touch, Pad, Keyboard }

	public struct Finger
	{
		public int id;
		public Vector2 pos;
		public bool began;
		public Finger(int i, Vector2 p, bool b) { id = i; pos = p; began = b; }
	}

	public struct Button
	{
		public string label;
		public int actions;     // bit mask of Rewired action ids
		public float tune;      // value for the Tune axis (22) while held
		public float vertical;  // up (1) or down (-1) on the move and menu axes while held
		public Vector2 center;  // screen pixels, y up
		public float radius;
		public float alpha;     // how strongly it is drawn
	}

	private enum Role { Stick, Aim, Tap, Button, Pointer, Dead }

	private class Track
	{
		public int id;
		public Role role;
		public int button = -1;
		public Vector2 origin, pos, start, last;
		public float time;
		public int steps;
		public bool left, seen, moved, dragged, clicked;
	}

	public const int ActionAim = 5, ActionFire = 9, ActionTune = 22;
	private const float DeadZone = 0.15f, RunAt = 1.05f, Follow = 1.25f, TapTime = 0.25f,
		DragAt = 0.3f, EventHold = 0.3f, PointerHold = 0.5f;
	private const int HoverSteps = 3; // frames the cursor rests on an entry before the click

	public static readonly List<Button> Buttons = new List<Button>();
	public static Source source = Source.Touch;
	public static Mode mode = Mode.Menu;
	public static Vector2 Move, Peek, UiMove;
	/// <summary>The right side turns the view instead of being a stick; Look: how far fingers moved in this frame, in screen heights.</summary>
	public static bool LookMode;
	public static Vector2 Look;
	public static bool Click;       // this frame is a tap in a cursor menu
	public static bool PointerOver; // set by MenuMouse: the cursor is on an entry
	public static bool MapDrag, ScreenButton;
	public static bool Run, AimLatched;
	public static float Tune;
	public static bool AimHoldsButton = true; // game setting "hold to aim": the latch keeps the button down

	private static readonly List<Track> tracks = new List<Track>();
	private static int held;
	private static Vector2 size = new Vector2(1920f, 1080f);
	private static bool padWas;
	private static float lastTouch = -100f;
	private static int clickIn = -1;
	private static int pointerFrame = -10;
	private static int frame = -1;
	/// <summary>For tests: puts in fingers that nobody has.</summary>
	public static System.Action<List<Finger>> fake;
	private static readonly List<Finger> fingers = new List<Finger>();
	private static EventWalking walking;
	private static float walkingCheck;

	public static bool Visible { get { return source == Source.Touch; } }
	public static bool TwoStick { get { return mode == Mode.Play || mode == Mode.Aiming || mode == Mode.Foto || mode == Mode.Walk; } }
	public static float StickRadius { get { return size.y * 0.12f; } }
	/// <summary>In cutscenes and menus the button shows only for a while after a touch, and works only while it shows.</summary>
	public static bool Brief { get { return mode == Mode.Cutscene || mode == Mode.Menu || mode == Mode.Pointer; } }
	public static bool BriefShown(float time) { return time - lastTouch < 3f; }
	/// <summary>MenuMouse reports that a cursor menu is up.</summary>
	public static void PointerMenu(bool over) { pointerFrame = Time.frameCount; PointerOver = over; }
	/// <summary>The left click for MenuMouse.</summary>
	public static bool PointerClick() { return Visible ? Click : Input.GetMouseButtonDown(0); }
	public static bool Held(int action) { return (held & (1 << action)) != 0; }

	public static bool ButtonHeld(int index)
	{
		foreach (Track t in tracks) if (t.role == Role.Button && t.button == index) return true;
		return false;
	}

	/// <summary>Stick ring to draw: which = 0 move, 1 aim.</summary>
	public static bool Stick(int which, out Vector2 origin, out Vector2 pos)
	{
		foreach (Track t in tracks)
		{
			if (which == 0 ? t.role != Role.Stick : t.role != Role.Aim) continue;
			if (which == 1 && LookMode) break;
			origin = t.origin; pos = t.pos;
			return which == 1 || mode != Mode.Event || t.moved;
		}
		origin = pos = Vector2.zero;
		return false;
	}

	/// <summary>Reads the devices once per frame.</summary>
	public static void Poll()
	{
		if (frame == Time.frameCount) return;
		frame = Time.frameCount;
		fingers.Clear();
		LookMode = PortView.Steers;
		for (int i = 0; i < Input.touchCount; i++)
		{
			Touch t = Input.GetTouch(i);
			if (t.phase == TouchPhase.Ended || t.phase == TouchPhase.Canceled) continue;
			fingers.Add(new Finger(t.fingerId, t.position, t.phase == TouchPhase.Began));
		}
		if (fake != null) fake(fingers);
		AimHoldsButton = PlayerAttack.AimType == PlayerAttack.aimType.hold;
		bool armed = InventoryManager.EquippedWeapon != null;
		Step(fingers, new Vector2(Screen.width, Screen.height), Screen.safeArea, CurrentMode(), armed,
			RadioManager.moduleInstalled, RadioManager.tuner, InventoryBase.Screen,
			PortGamepad.Connected, PortGamepad.Active, KeyboardUsed(), Time.unscaledTime,
			InventoryBase.Screen == 0 || InventoryBase.Screen == 2 && !DiagonisticModuleSelector.scrollingBooks);
		if (mode == Mode.Inventory && InventoryBase.Screen == 0)
		{
			// Scrolling recentres the map when it starts and stops, so it stays on after the finger is lifted. BACK ends it.
			if (ScreenButton) MinimapScroller.scrolling = false;
			else if (MapDrag && !MinimapScroller.noData) MinimapScroller.scrolling = true;
		}
	}

	// A key that is neither a mouse button (Android reports the first touch as one), a pad button nor the back key.
	private static bool KeyboardUsed()
	{
		if (!Input.anyKeyDown || Input.touchCount > 0) return false;
		if (Input.GetKeyDown(KeyCode.Escape) || Input.GetMouseButton(0) || Input.GetMouseButton(1) || Input.GetMouseButton(2)) return false;
		for (int b = 0; b < 20; b++) if (Input.GetKey(KeyCode.JoystickButton0 + b)) return false;
		return true;
	}

	private static Mode CurrentMode()
	{
		if (Time.frameCount - pointerFrame <= 1) return Mode.Pointer;
		// The title and loading scenes have no player and leave gameState at its default, play.
		if (!PlayerState.pcs) return Mode.Menu;
		switch (PlayerState.gameState)
		{
			case PlayerState.gameStates.play:
				if (EideticModule.fotoMode) return Mode.Foto;
				return PlayerState.aiming ? Mode.Aiming : Mode.Play;
			case PlayerState.gameStates.traversing: return Mode.Play;
			case PlayerState.gameStates.inventory: return Mode.Inventory;
			case PlayerState.gameStates.eventScreen:
				if (EideticModule.fotoMode) return Mode.Foto;
				if (Time.unscaledTime >= walkingCheck)
				{
					walkingCheck = Time.unscaledTime + 0.5f;
					walking = Object.FindObjectOfType<EventWalking>();
				}
				return (walking && walking.isActiveAndEnabled && walking.canMove && walking.point && walking.point._active) ? Mode.Walk : Mode.Event;
			case PlayerState.gameStates.dialogue: return Mode.Dialogue;
			case PlayerState.gameStates.book: return Mode.Book;
			case PlayerState.gameStates.cutscene: return Mode.Cutscene;
			default: return Mode.Menu;
		}
	}

	public static void ResetAll()
	{
		tracks.Clear(); Buttons.Clear(); held = 0; Move = Peek = UiMove = Look = Vector2.zero; Tune = 0f; LookMode = false;
		Click = PointerOver = MapDrag = ScreenButton = false; clickIn = -1;
		Run = AimLatched = padWas = false; lastTouch = -100f; source = Source.Touch; mode = Mode.Menu;
	}

	public static void Step(List<Finger> now, Vector2 screen, Rect safe, Mode newMode, bool armed, bool radio, bool tuner,
		int inventoryScreen, bool padConnected, bool padActive, bool keyboard, float time,
		bool lockVertical = false)
	{
		size = screen;
		// ---- which input is in use ----
		bool wake = false;
		bool began = false;
		foreach (Finger f in now) began |= f.began;
		if (padConnected && !padWas) source = Source.Pad;
		else if (!padConnected && padWas) source = Source.Touch;
		padWas = padConnected;
		if (began)
		{
			wake = source != Source.Touch;
			source = Source.Touch;
		}
		else if (now.Count == 0)
		{
			if (padActive) source = Source.Pad;
			else if (keyboard) source = Source.Keyboard;
		}

		// ---- screen change: fingers already down do nothing in the new screen, except the move stick ----
		bool wasPlay = mode == Mode.Play || mode == Mode.Aiming;
		bool isPlay = newMode == Mode.Play || newMode == Mode.Aiming;
		if (newMode != mode && !(wasPlay && isPlay))
		{
			foreach (Track t in tracks) if (t.role != Role.Stick || newMode == Mode.Pointer) t.role = Role.Dead;
			clickIn = -1;
		}
		if (!isPlay || !armed || !AimHoldsButton || source != Source.Touch) AimLatched = false;
		Mode oldMode = mode;
		mode = newMode;
		Layout(safe, radio, tuner, inventoryScreen, oldMode);

		// ---- fingers ----
		held = 0; Tune = 0f; Move = Peek = UiMove = Look = Vector2.zero; Run = Click = MapDrag = ScreenButton = false;
		foreach (Track t in tracks) t.seen = false;
		foreach (Finger f in now)
		{
			Track t = tracks.Find(x => x.id == f.id && !x.seen);
			if (t != null && f.began) { tracks.Remove(t); t = null; }
			if (t == null) { t = Begin(f, time, wake && TwoStick, armed); tracks.Add(t); }
			t.last = t.steps == 0 ? f.pos : t.pos;
			t.pos = f.pos;
			t.seen = true;
			t.steps++;
			if ((t.pos - t.start).magnitude > StickRadius * DragAt) t.dragged = true;
			if ((t.pos - t.origin).magnitude > StickRadius * DeadZone) t.moved = true;
		}
		if (now.Count > 0) lastTouch = time;
		for (int i = tracks.Count - 1; i >= 0; i--)
		{
			Track t = tracks[i];
			if (t.seen) continue;
			// A short tap on the left half is Use where things are tapped (the stick needs a drag).
			if (t.role == Role.Stick && !t.moved && time - t.time <= TapTime
				&& (mode == Mode.Event || mode == Mode.Dialogue || mode == Mode.Book)) held |= 1 << 2 | 1 << 3;
			if (t.role == Role.Tap && mode == Mode.Event && !t.dragged && time - t.time <= EventHold) held |= 1 << 2 | 1 << 3;
			if (t.role == Role.Pointer && !t.dragged && !t.clicked) clickIn = Mathf.Max(0, HoverSteps - t.steps);
			tracks.RemoveAt(i);
		}
		if (clickIn >= 0 && clickIn-- == 0) Click = true;

		// ---- values ----
		int taps = 0;
		float buttonAxis = 0f;
		foreach (Track t in tracks)
		{
			switch (t.role)
			{
				case Role.Stick:
				{
					Vector2 d = Drag(t);
					Move = d.magnitude < DeadZone ? Vector2.zero : Vector2.ClampMagnitude(d, 1f);
					Run = d.magnitude > RunAt;
					UiMove = Move;
					if (mode == Mode.Inventory)
					{
						// One direction at a time, and no up/down where that would leave the screen.
						if (Mathf.Abs(UiMove.x) >= Mathf.Abs(UiMove.y)) UiMove.y = 0f; else UiMove.x = 0f;
						if (lockVertical) UiMove.y = 0f;
						MapDrag = inventoryScreen == 0 && Move != Vector2.zero;
					}
					break;
				}
				case Role.Aim: if (LookMode && isPlay) Look += (t.pos - t.last) / size.y; else AimFrom(t); break;
				case Role.Tap:
					if (mode != Mode.Event || !t.dragged && time - t.time > EventHold) taps++;
					else if (tracks.Exists(x => x != t && x.role == Role.Tap)) { taps += 2; t.dragged = true; } // Cancel, and no Use when lifted
					break;
				case Role.Pointer:
					// Kept still on an entry: press it and hold Confirm (deleting a profile wants it held).
					if (t.clicked && PointerOver) held |= 1 << 3;
					if (!t.clicked && !t.dragged && PointerOver && time - t.time > PointerHold) { t.clicked = true; Click = true; }
					break;
				case Role.Button:
				{
					Button b = Buttons[t.button];
					held |= b.actions;
					if (b.tune != 0f) Tune = b.tune;
					if (b.vertical != 0f) { buttonAxis = b.vertical; ScreenButton = true; }
					if (LookMode && isPlay) { if (b.actions == 1 << ActionFire || b.actions == 1 << ActionAim || b.actions == (1 << 2 | 1 << 3)) Look += (t.pos - t.last) / size.y; }
					else if (b.actions == 1 << ActionFire && isPlay) AimFrom(t);
					break;
				}
			}
		}
		if (buttonAxis != 0f) Move = UiMove = new Vector2(0f, buttonAxis);
		if (taps == 1) held |= 1 << 2 | 1 << 3;
		else if (taps > 1) held |= 1 << 4;
		if (armed && AimHoldsButton)
		{
			held &= ~(1 << ActionAim);
			if (AimLatched) held |= 1 << ActionAim;
		}
	}

	private static Vector2 Drag(Track t)
	{
		Vector2 d = (t.pos - t.origin) / StickRadius;
		// Follow the finger if it drags past the ring, so the stick never sticks at the edge.
		if (d.magnitude > Follow) { t.origin = t.pos - d.normalized * Follow * StickRadius; d = d.normalized * Follow; }
		return d;
	}

	private static void AimFrom(Track t)
	{
		Vector2 d = Drag(t);
		if (d.magnitude >= DeadZone) Peek = Vector2.ClampMagnitude(d, 1f);
	}

	private static Track Begin(Finger f, float time, bool wake, bool armed)
	{
		Track t = new Track { id = f.id, origin = f.pos, pos = f.pos, start = f.pos, time = time, left = f.pos.x < size.x * 0.5f };
		int hit = -1;
		float best = 1.2f; // a little larger than drawn
		for (int i = 0; i < Buttons.Count && (!Brief || BriefShown(time)); i++)
		{
			float d = Vector2.Distance(f.pos, Buttons[i].center) / Buttons[i].radius;
			if (d < best) { best = d; hit = i; }
		}
		if (hit >= 0)
		{
			t.role = wake ? Role.Dead : Role.Button;
			t.button = hit;
			if (!wake && Buttons[hit].actions == 1 << ActionAim && armed && AimHoldsButton) AimLatched = !AimLatched;
			return t;
		}
		if (mode == Mode.Pointer)
		{
			t.role = tracks.Exists(x => x.role == Role.Pointer) ? Role.Dead : Role.Pointer; // Unity's mouse is the first touch
			return t;
		}
		if (t.left || mode == Mode.Inventory && layoutKey % 16 == 0)
		{
			bool taken = tracks.Exists(x => x.role == Role.Stick);
			t.role = taken ? Role.Dead : Role.Stick;
		}
		else if (TwoStick) t.role = wake || tracks.Exists(x => x.role == Role.Aim) ? Role.Dead : Role.Aim;
		else t.role = mode == Mode.Inventory ? Role.Dead : Role.Tap;
		return t;
	}

	// ---- layout: centres in fractions of the screen height from the safe area's edges ----
	private static Rect area;

	private static void Add(string label, bool right, float x, float y, float r, int actions, float tune = 0f, float vertical = 0f)
	{
		float h = size.y, alpha = PortControls.Alpha;
		// The player's own place and size, in gameplay only: other screens reuse the same labels at other places.
		PortControls.Place own;
		if ((mode == Mode.Play || mode == Mode.Aiming) && PortControls.Touch(label, out own))
		{
			if (own.hidden) return;
			right = own.right; r = own.r;
			if (own.alpha > 0f) alpha = own.alpha;
			// stays on the screen when the file comes from another phone
			x = Mathf.Clamp(own.x, 0f, area.width / h); y = own.y;
		}
		Buttons.Add(new Button
		{
			label = label, actions = actions, tune = tune, vertical = vertical, radius = r * h, alpha = alpha,
			center = new Vector2(right ? area.xMax - x * h : area.xMin + x * h, y * h)
		});
	}

	private static int layoutKey = -1;

	private static void Layout(Rect safe, bool radio, bool tuner, int inventoryScreen, Mode oldMode)
	{
		int key = (int)mode * 64 + (radio ? 32 : 0) + (tuner ? 16 : 0) + Mathf.Clamp(inventoryScreen, 0, 3);
		if (key == layoutKey && safe == area && Buttons.Count > 0) return;
		// Keep a finger on its button when only the set of buttons around it changes (e.g. AIM starts aiming).
		var old = new List<Button>(Buttons);
		layoutKey = key;
		area = safe;
		Buttons.Clear();
		switch (mode)
		{
			case Mode.Play:
			case Mode.Aiming:
				Add("FIRE", true, 0.16f, 0.20f, 0.095f, 1 << ActionFire);
				Add("AIM", true, 0.39f, 0.13f, 0.075f, 1 << ActionAim);
				Add("RELOAD", true, 0.38f, 0.33f, 0.06f, 1 << 10);
				Add("TOOL", true, 0.11f, 0.64f, 0.06f, 1 << 29);
				Add("PAUSE", false, 0.10f, 0.90f, 0.05f, 1 << 8);
				if (mode == Mode.Play)
				{
					Add("USE", true, 0.17f, 0.43f, 0.08f, 1 << 2 | 1 << 3);
					Add("BAG", true, 0.10f, 0.90f, 0.06f, 1 << 6);
					Add("MAP", true, 0.25f, 0.90f, 0.06f, 1 << 14);
					if (radio) Add("RADIO", true, 0.40f, 0.90f, 0.06f, 1 << 21);
				}
				if (tuner) AddTune();
				break;
			case Mode.Foto:
				Add("OK", true, 0.16f, 0.20f, 0.095f, 1 << 2 | 1 << 3);
				Add("BACK", true, 0.39f, 0.13f, 0.075f, 1 << 4);
				Add("TOOL", true, 0.11f, 0.64f, 0.06f, 1 << 29);
				Add("BAG", true, 0.10f, 0.90f, 0.06f, 1 << 6);
				break;
			case Mode.Walk:
				Add("USE", true, 0.16f, 0.20f, 0.095f, 1 << 2 | 1 << 3);
				Add("BACK", true, 0.39f, 0.13f, 0.075f, 1 << 4);
				Add("PAUSE", false, 0.10f, 0.90f, 0.05f, 1 << 8);
				break;
			case Mode.Inventory:
				if (inventoryScreen != 0) Add("OK", true, 0.16f, 0.20f, 0.095f, 1 << 2 | 1 << 3);
				Add("BACK", true, 0.39f, 0.13f, 0.075f, 1 << 4);
				Add("CLOSE", true, 0.10f, 0.90f, 0.06f, 1 << 6);
				if (inventoryScreen == 0) Add("ITEMS", true, 0.10f, 0.72f, 0.06f, 0, 0f, 1f);
				if (inventoryScreen == 1)
				{
					Add("RADIO", true, 0.10f, 0.72f, 0.06f, 0, 0f, 1f);
					Add("MAP", true, 0.10f, 0.56f, 0.06f, 0, 0f, -1f);
				}
				if (inventoryScreen == 2) Add("ITEMS", true, 0.10f, 0.56f, 0.06f, 0, 0f, -1f);
				if (inventoryScreen == 0)
				{
					Add("FLOOR +", false, 0.10f, 0.70f, 0.06f, 1 << 17);
					Add("FLOOR -", false, 0.10f, 0.54f, 0.06f, 1 << 16);
				}
				if (inventoryScreen == 2) AddTune();
				break;
			case Mode.Event:
				Add("BACK", true, 0.10f, 0.12f, 0.07f, 1 << 4);
				Add("BAG", true, 0.10f, 0.90f, 0.06f, 1 << 6);
				if (radio) Add("RADIO", true, 0.10f, 0.74f, 0.06f, 1 << 21);
				Add("PAUSE", false, 0.10f, 0.90f, 0.05f, 1 << 8);
				if (tuner) AddTune();
				break;
			case Mode.Dialogue:
			case Mode.Book:
				Add("BACK", true, 0.10f, 0.12f, 0.07f, 1 << 4);
				if (tuner) AddTune();
				break;
			case Mode.Cutscene:
				Add("SKIP", true, 0.10f, 0.90f, 0.06f, 1 << 4);
				break;
			case Mode.Menu:
			case Mode.Pointer:
				Add("BACK", false, 0.10f, 0.90f, 0.05f, 1 << 4);
				break;
		}
		foreach (Track t in tracks)
		{
			if (t.role != Role.Button) continue;
			int a = t.button < old.Count ? old[t.button].actions : 0;
			float tu = t.button < old.Count ? old[t.button].tune : 0f;
			float ve = t.button < old.Count ? old[t.button].vertical : 0f;
			t.button = ve != 0f ? -1 : Buttons.FindIndex(x => x.actions == a && x.tune == tu && x.vertical == 0f);
			if (t.button < 0) t.role = Role.Dead;
		}
	}

	private static void AddTune()
	{
		Add("TUNE -", false, 0.10f, 0.70f, 0.06f, 0, -1f);
		Add("TUNE +", false, 0.26f, 0.70f, 0.06f, 0, 1f);
	}
}
