// SIGNALIS Android port - mod "Camera" ("view=first" or "view=shoulder" in mobile.ini): the rooms seen through Elster's eyes
// or over her shoulder instead of from above.
// The idea is that of the PC mod "Camera Perspective Change Mod" by Cristiferbeast (nexusmods.com/signalis/mods/7). Nothing
// was taken from that mod and its file was not opened: this is the port's own code, made from the game's own scripts.
// In the game the floor is the x/y plane, and up is -z. The room camera is only moved and turned after all LateUpdates and put
// back when something else than a room is shown, so cutscenes, close-ups, menus and the photo mode stay as they are.
// Controls (called by CharacterAction): the left stick walks as seen from the camera; the right stick of a gamepad turns the view,
// on the screen the right side does it by as much as the finger moves (PortTouch.Look). The gun and the lamp point where the player
// looks. Slower while aiming. Up and down can be turned around with the game's own option. Run + stick back on a gamepad is
// a quick turn, as in the game's tank controls. With "Auto aim" the view follows the enemy until the player looks away.
// With the game's tank controls the camera follows Elster instead.
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.SceneManagement;

public static class PortView
{
	public enum View { Off, First, Shoulder }
	public static View view;
	/// <summary>Where the player looks: degrees on the map, 0 = up on the map, 90 = right. pitch: up is positive.</summary>
	public static float yaw, pitch;
	/// <summary>True while the room camera is ours.</summary>
	public static bool Active { get { return cam; } }
	/// <summary>True while the player turns the view himself.</summary>
	public static bool Steers { get { return cam && !Cheats.tankMode && PlayerState.gameState == PlayerState.gameStates.play; } }
	/// <summary>A setting of the launcher.</summary>
	public static float speed = 1f;
	/// <summary>For tests: these sticks instead of the real ones.</summary>
	public static bool test;
	public static Vector2 testMove, testPeek;

	private const float TurnSpeed = 170f, TiltSpeed = 90f; // degrees per second, stick
	private const float Swipe = 190f; // degrees for a finger across the height of the screen
	private const float Eye = 8.9f, Distance = 10.5f, Side = 2.6f, Above = 1.1f, Field = 58f, Close = 5f;
	private const float SignHeight = 5.9f; // on the door, where the game's own camera shows it
	private static float Level { get { return view == View.Shoulder ? -10f : -5f; } }
	private static readonly Vector3 up = Vector3.back;

	private static Camera cam, veil;
	private static bool flat, veilFlat;
	private static float near, far, angle, size, veilNear, veilFar, veilAngle;
	private static Quaternion turned;
	private static Vector3 place;
	private static Room room;
	private static Scene scene;
	private static LayerMask walls;
	private static float quick;
	private static bool hidden;
	private static Transform lamp, cross;
	private static Quaternion lampTurned;
	private static readonly List<KeyValuePair<Renderer, ShadowCastingMode>> body = new List<KeyValuePair<Renderer, ShadowCastingMode>>();
	private static readonly List<Renderer> dust = new List<Renderer>();
	private sealed class Sign
	{
		public Transform at;
		public Quaternion turned;
		public Vector3 place, size;
		// of a door
		public DoorInteractionPopup door;
		public DoorInteractionPopupIcons icons;
		public Vector3 block, bar;
		public bool done;
	}
	// The game has the door signs lying for doors at the sides and upside down for doors below. On a door seen from the front the upright ones fit.
	private static readonly Dictionary<DoorInteractionPopupIcons, DoorInteractionPopupIcons> upright = new Dictionary<DoorInteractionPopupIcons, DoorInteractionPopupIcons>();
	private static readonly List<Sign> signs = new List<Sign>();

	public static Vector3 Forward { get { float a = yaw * Mathf.Deg2Rad; return new Vector3(Mathf.Sin(a), Mathf.Cos(a), 0f); } }
	private static Quaternion Look { get { return Quaternion.LookRotation(Forward, up) * Quaternion.Euler(-pitch, 0f, 0f); } }

	private static bool Wanted()
	{
		if (view == View.Off || !PlayerState.player || !PlayerState.cameraMain || !PlayerState.cameraMain.isActiveAndEnabled || EideticModule.fotoMode) return false;
		PlayerState.gameStates s = PlayerState.gameState;
		return s == PlayerState.gameStates.play || s == PlayerState.gameStates.dialogue || s == PlayerState.gameStates.traversing;
	}

	private static float Heading()
	{
		Vector3 f = PlayerState.player.transform.forward;
		return Mathf.Atan2(f.x, f.y) * Mathf.Rad2Deg;
	}

	/// <summary>Called by CharacterAction after it has read the sticks, before PortAutoAim.</summary>
	public static void Apply(ref Vector2 move, ref Vector2 peek)
	{
		if (!Active || PlayerState.gameState != PlayerState.gameStates.play) return;
		if (test) { move = testMove; peek = testPeek; }
		if (Cheats.tankMode) return;
		CharacterAction c = PlayerState.input;
		float k = speed * (PlayerState.aiming ? 0.55f : 1f), dt = Time.unscaledDeltaTime < 0.1f ? Time.unscaledDeltaTime : 0.1f;
		if (Time.timeScale == 0f) dt = 0f;
		// the stick is slow near its middle, so that aiming is possible
		Vector2 look = new Vector2(peek.x * Mathf.Abs(peek.x) * TurnSpeed, peek.y * Mathf.Abs(peek.y) * TiltSpeed) * dt + PortTouch.Look * Swipe;
		if (PlayerState.invertYAxisInFirstPerson) look.y = -look.y;
		if (quick == 0f && PortTouch.source == PortTouch.Source.Pad && c.Sprint.WasPressed && move.y < -0.7f && !PlayerState.aiming) quick = 180f;
		if (quick > 0f) { float q = Mathf.Min(quick, 720f * dt); yaw += q; quick -= q; move = Vector2.zero; }
		yaw = Mathf.Repeat(yaw + look.x * k, 360f);
		pitch = Mathf.Clamp(pitch + look.y * k, -55f, 45f);
		CharacterAimPoint enemy = PortAutoAim.Target;
		if (PortAutoAim.on && enemy && PlayerState.aiming && look == Vector2.zero)
		{
			Vector3 to = enemy.TargetPoint.position - PlayerState.player.transform.position;
			yaw = Mathf.Repeat(Mathf.MoveTowardsAngle(yaw, Mathf.Atan2(to.x, to.y) * Mathf.Rad2Deg, 200f * dt), 360f);
		}
		Vector3 f = Forward;
		move = Turned(move);
		// the game turns Elster and her gun to this direction. The aim type "quick" aims as long as the stick is pushed, so there only with the aim button
		bool push = PlayerAttack.AimType == PlayerAttack.aimType.quick;
		peek = !push || c.Aim.IsPressed || c.AimAlt.IsPressed ? new Vector2(f.x, f.y) : Vector2.zero;
	}

	/// <summary>A stick as seen from the camera, turned to the map. Unchanged while the mod does nothing.</summary>
	public static Vector2 Turned(Vector2 v)
	{
		if (!Steers) return v;
		Vector3 f = Forward;
		return new Vector2(f.y * v.x + f.x * v.y, -f.x * v.x + f.y * v.y);
	}

	// The game moves Elster in physics steps, 50 in a second, and the picture is drawn more often: in every third to sixth picture she
	// would hardly move. From above nobody sees that, close to her everything shakes. So she and the camera are drawn where she is between two
	// steps, and a little softened because walls push her back and forth. Only for the picture: Back() puts her at her real place
	// before the next frame begins, so walking, hits and doors stay the same.
	private const float Soft = 0.05f; // seconds
	private static Transform moved;
	private static Vector3 real, before, lastStep, shown, trueLast;
	private static bool known;

	public static void Back()
	{
		// not when something has put her elsewhere in the meantime
		if (moved && (moved.position - shown).sqrMagnitude < 1E-6f) moved.position = real;
		moved = null;
	}

	public static void BeforeStep() { if (cam && PlayerState.player) before = PlayerState.player.transform.position; }

	public static void AfterStep()
	{
		if (!cam || !PlayerState.player) return;
		lastStep = PlayerState.player.transform.position - before;
		if (lastStep.sqrMagnitude > 4f) lastStep = Vector3.zero; // put somewhere else, not walked
	}

	private static void Smooth()
	{
		Transform p = PlayerState.player.transform;
		real = p.position;
		float part = Mathf.Clamp01((Time.time - Time.fixedTime) / Time.fixedDeltaTime);
		Vector3 between = real - lastStep * (1f - part);
		if (!known || (real - trueLast).sqrMagnitude > 9f || (between - shown).sqrMagnitude > 16f) shown = between;
		else shown = Vector3.Lerp(between, shown, Mathf.Exp(-Time.deltaTime / Soft));
		known = true;
		trueLast = real;
		moved = p;
		p.position = shown;
	}

	/// <summary>Every frame after all LateUpdates, before the first camera draws.</summary>
	public static void Frame()
	{
		if (view == View.Off && !cam) return;
		if (!Wanted()) { Leave(); return; }
		if (cam != PlayerState.cameraMain) { Leave(); Take(); }
		if (room != PlayerState.currentRoom || PlayerState.gameState == PlayerState.gameStates.traversing) { room = PlayerState.currentRoom; yaw = Heading(); pitch = Level; }
		if (Cheats.tankMode) yaw = Mathf.LerpAngle(yaw, Heading(), 1f - Mathf.Exp(-10f * Time.deltaTime));

		Smooth();
		Quaternion q = Look;
		Vector3 head = PlayerState.player.transform.position + up * Eye, at = head;
		if (view == View.Shoulder)
		{
			// first beside her, then back, as far as the walls let it
			// a wall moves it in at once, afterwards it goes out again slowly
			Vector3 beside = q * Vector3.right * Side + up * Above, rear = q * Vector3.back;
			aside = Mathf.Min((Free(head, head + beside) - head).magnitude, aside + 6f * Time.deltaTime);
			at = head + beside.normalized * aside;
			behind = Mathf.Min((Free(at, at + rear * Distance) - at).magnitude, behind + 20f * Time.deltaTime);
			at += rear * behind;
		}
		Hide(view == View.First || (at - head).magnitude < Close); // with a wall behind her she would fill the picture
		cam.orthographic = false;
		cam.fieldOfView = Field;
		cam.nearClipPlane = 0.3f;
		cam.farClipPlane = 600f;
		cam.transform.SetPositionAndRotation(at, q);
		if (veil)
		{
			// its picture lies on the enemies' veils by the place on the screen, so it must see the same
			veil.orthographic = false; veil.fieldOfView = Field; veil.nearClipPlane = cam.nearClipPlane; veil.farClipPlane = cam.farClipPlane;
		}
		if (lamp) lamp.rotation = q;
		if (cross) cross.rotation = q;
		foreach (var s in signs)
		{
			if (!s.at || !s.at.gameObject.activeInHierarchy) continue;
			if (!s.door) s.at.rotation = q;
			else if (!s.done) { s.done = true; OnDoor(s); }
		}
	}

	/// <summary>Puts a door sign flat on the middle of its door. In the game it hangs in the air, where it looks right from above.</summary>
	private static void OnDoor(Sign s)
	{
		Doorway_Double d = s.door.door ? s.door.door.door : null;
		if (!d || !d.PortLeft || !d.PortRight) return;
		// measured along the axes of the door, because some doors stand askew on the map
		Quaternion axes = s.at.parent ? s.at.parent.rotation : Quaternion.identity, back = Quaternion.Inverse(axes);
		bool any = false;
		Bounds b = new Bounds();
		foreach (Transform leaf in new[] { d.PortLeft, d.PortRight })
			foreach (MeshFilter m in leaf.GetComponentsInChildren<MeshFilter>())
			{
				if (!m.sharedMesh) continue;
				Bounds own = m.sharedMesh.bounds;
				for (int i = 0; i < 8; i++)
				{
					Vector3 corner = own.center + Vector3.Scale(own.extents, new Vector3((i & 1) * 2 - 1, (i & 2) - 1, (i & 4) / 2 - 1));
					corner = back * m.transform.TransformPoint(corner);
					if (!any) b = new Bounds(corner, Vector3.zero); else b.Encapsulate(corner);
					any = true;
				}
			}
		if (!any)
		{
			// the elevators have an open doorway without leaves: there the sign hangs where the leaves of the other doors are
			if (!s.icons || !s.icons.name.EndsWith("N") || axes != Quaternion.identity) return;
			Vector3 p = s.at.position, k = s.at.parent ? s.at.parent.lossyScale : Vector3.one;
			b = new Bounds(new Vector3(p.x, p.y + 3f * k.y, -6.5f), new Vector3(11f, 1.8f * k.y, 13f));
		}
		// a door is wide and thin; the sign hangs on the side of the room
		bool side = b.size.x < b.size.y;
		Vector3 from = back * s.at.position - b.center, into = side ? new Vector3(from.x < 0f ? 1f : -1f, 0f, 0f) : new Vector3(0f, from.y < 0f ? 1f : -1f, 0f);
		Vector3 face = b.center - into * ((side ? b.extents.x : b.extents.y) + (side ? 0.05f : 0.3f)); // doors at the sides lean back a little
		// the height above the floor: the game hangs every sign 6.86 above it (some leaves reach below the floor)
		face.z = (back * s.at.position).z + 6.86f * (s.at.parent ? Mathf.Abs(s.at.parent.lossyScale.z) : 1f) - SignHeight;
		if (!side && b.size.x < 8f) face.x += from.x; // only one leaf is there: the sign of the game is in the middle of the door
		s.at.rotation = axes * Quaternion.LookRotation(into, up);
		s.at.position = axes * face;
		// the rooms are stretched, the sign is not
		Vector3 w = s.at.parent ? s.at.parent.lossyScale : Vector3.one;
		s.at.localScale = new Vector3(1f / Mathf.Max(0.1f, Mathf.Abs(side ? w.y : w.x)), 1f / Mathf.Max(0.1f, Mathf.Abs(w.z)), 1f);
		s.door.block.transform.localPosition = Vector3.zero;
		s.door.bar.transform.localPosition = new Vector3(-0.2f, 0.2f, 0f);
		DoorInteractionPopupIcons mine = s.icons, n;
		if (!mine || !north || mine == north) return;
		if (!upright.TryGetValue(mine, out n) || !n)
		{
			n = ScriptableObject.CreateInstance<DoorInteractionPopupIcons>();
			n.hideFlags = HideFlags.DontSave;
			n.Open = north.Open; n.Locked = north.Locked; n.Malfunction = north.Malfunction;
			n.LockedBar = mine.LockedBar; n.MalfunctionBar = mine.MalfunctionBar; n.barDelay = mine.barDelay;
			upright[mine] = n;
		}
		s.door.icons = n;
	}
	private static DoorInteractionPopupIcons north;

	private static float aside, behind;
	private static PixelPerfectCameraLocal grid;

	private static Vector3 Free(Vector3 from, Vector3 to)
	{
		RaycastHit hit;
		Vector3 d = to - from;
		return Physics.SphereCast(from, 0.6f, d.normalized, out hit, d.magnitude, walls, QueryTriggerInteraction.Ignore) ? from + d.normalized * hit.distance : to;
	}

	private static void Take()
	{
		cam = PlayerState.cameraMain;
		flat = cam.orthographic; near = cam.nearClipPlane; far = cam.farClipPlane; angle = cam.fieldOfView; size = cam.orthographicSize;
		turned = cam.transform.localRotation; place = cam.transform.localPosition;
		room = null;
		// the game moves this camera to the nearest whole pixel right before it draws; from close by that is a shaking
		grid = cam.GetComponent<PixelPerfectCameraLocal>();
		if (grid && !grid.enabled) grid = null;
		if (grid) grid.enabled = false;
		if (scene != SceneManager.GetActiveScene())
		{
			scene = SceneManager.GetActiveScene();
			signs.Clear();
			foreach (interactionPopup p in Object.FindObjectsOfType<interactionPopup>(true)) if (p.SR) Add(p.SR.transform, null);
			foreach (DoorInteractionPopup p in Object.FindObjectsOfType<DoorInteractionPopup>(true)) if (p.block && p.bar) Add(p.transform, p);
		}
		EnemyFXOption o = EnemyFXOption.instance;
		veil = o && o.EnemyCam ? o.EnemyCam.GetComponent<Camera>() : null;
		if (veil) { veilFlat = veil.orthographic; veilNear = veil.nearClipPlane; veilFar = veil.farClipPlane; veilAngle = veil.fieldOfView; }
		PlayerAim aim = Object.FindObjectOfType<PlayerAim>();
		walls = aim ? aim.blockerMask : (LayerMask)0;
		cross = aim ? aim.crosshair : null;
		lamp = null;
		foreach (Light l in PlayerState.player.GetComponentsInChildren<Light>(true))
			if (l.cookie && (l.cookie.name == "FlashLegacyCube" || l.cookie == PortFlashlight.side)) { lamp = l.transform; lampTurned = lamp.localRotation; break; }
		body.Clear(); dust.Clear();
		quick = 0f; hidden = false;
		known = false; lastStep = Vector3.zero; aside = behind = 100f;
	}

	private static void Add(Transform t, DoorInteractionPopup door)
	{
		Sign s = new Sign { at = t, turned = t.localRotation, place = t.localPosition, size = t.localScale, door = door };
		if (door)
		{
			s.icons = door.icons; s.block = door.block.transform.localPosition; s.bar = door.bar.transform.localPosition;
			if (!north && door.icons && door.icons.name == "Door Icons N") north = door.icons;
		}
		signs.Add(s);
	}

	/// <summary>Leaves only Elster's shadow. Also the blood and dust that fly out of her chest, right before the eyes.</summary>
	private static void Hide(bool yes)
	{
		if (hidden == yes) return;
		hidden = yes;
		if (yes)
		{
			foreach (ParticleSystemRenderer r in PlayerState.player.GetComponentsInChildren<ParticleSystemRenderer>(true))
				if (r.enabled) { r.enabled = false; dust.Add(r); }
			foreach (SkinnedMeshRenderer r in PlayerState.player.GetComponentsInChildren<SkinnedMeshRenderer>(true))
			{
				body.Add(new KeyValuePair<Renderer, ShadowCastingMode>(r, r.shadowCastingMode));
				r.shadowCastingMode = ShadowCastingMode.ShadowsOnly;
			}
			return;
		}
		foreach (var b in body) if (b.Key) b.Key.shadowCastingMode = b.Value;
		foreach (Renderer r in dust) if (r) r.enabled = true;
		body.Clear(); dust.Clear();
	}

	private static void Leave()
	{
		if (cam)
		{
			cam.orthographic = flat; cam.nearClipPlane = near; cam.farClipPlane = far; cam.fieldOfView = angle; cam.orthographicSize = size;
			cam.transform.localRotation = turned; cam.transform.localPosition = place;
		}
		if (grid) grid.enabled = true;
		grid = null;
		if (veil) { veil.orthographic = veilFlat; veil.nearClipPlane = veilNear; veil.farClipPlane = veilFar; veil.fieldOfView = veilAngle; }
		if (lamp) lamp.localRotation = lampTurned;
		Hide(false);
		foreach (var s in signs)
		{
			if (!s.at) continue;
			s.at.localRotation = s.turned;
			if (!s.door || !s.done) continue;
			s.done = false;
			s.at.localPosition = s.place; s.at.localScale = s.size;
			s.door.icons = s.icons; s.door.block.transform.localPosition = s.block; s.door.bar.transform.localPosition = s.bar;
		}
		cam = veil = null; lamp = cross = null;
	}
}
