// SIGNALIS Android port - draws the "Enemy FX Camera" only when its picture can be seen.
// That camera draws the whole room a second time, with three effects, into the texture "Enemy FX". Only one material
// uses the texture: monsterFX, the distorted veil around enemies. The game stops the camera while no enemy manager is
// at work, but only in levels with an EnemyManagerManager; elsewhere it runs all the time, also in levels without any
// enemy. On a PC nobody notices; on a phone it was about half of the drawing.
// Here the camera component stays off, and the camera is drawn by hand before all others, in frames where one of them has
// a veil (or a mirror) in view. The positions are final then, so nothing is a frame late. The game's own switches
// (EnemyFXOption: active or not) still count.
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.LowLevel;

public static class PortEnemyCam
{
	private static object owner;
	private static Camera cam;
	private static Texture picture;
	private static readonly List<Renderer> veils = new List<Renderer>();
	private static readonly Plane[] planes = new Plane[6];
	private static readonly List<Renderer> mirrors = new List<Renderer>();
	private const float Margin = 10f; // the view is 64 x 36 units
	private static bool hooked;
	private static int lastDrawn = -10;

	/// <summary>Number of veils in the level, and drawings since the level started (for tests and the log).</summary>
	public static int Veils { get { return veils.Count; } }
	public static int Drawn;

	/// <summary>Every frame: takes over the camera of a new level.</summary>
	public static void Update()
	{
		EnemyFXOption now = EnemyFXOption.instance;
		if (ReferenceEquals(now, owner)) { frames++; return; }
		if (veils.Count > 0 || frames > 0) Debug.Log("[PortEnemyCam] drawn in " + Drawn + " of " + frames + " frames");
		frames = 0;
		owner = now;
		Take(now);
		if (cam) Debug.Log("[PortEnemyCam] veils " + veils.Count + ", mirrors " + mirrors.Count);
	}
	private static int frames;

	public static void Take(EnemyFXOption option)
	{
		cam = null; veils.Clear(); mirrors.Clear(); lastDrawn = -10; Drawn = 0;
		Camera c = option && option.EnemyCam ? option.EnemyCam.GetComponent<Camera>() : null;
		if (!c || !c.enabled || !c.targetTexture) return; // some scenes ship with the camera switched off
		picture = c.targetTexture;
		foreach (Renderer r in Object.FindObjectsOfType<Renderer>(true))
			foreach (Material m in r.sharedMaterials)
				if (m && m.HasProperty("_MainTexture") && m.GetTexture("_MainTexture") == picture) { veils.Add(r); break; }
		foreach (MirrorCameraScript m in Object.FindObjectsOfType<MirrorCameraScript>(true))
		{
			Renderer r = m.MirrorObject ? m.MirrorObject.GetComponent<Renderer>() : null;
			if (r) mirrors.Add(r);
		}
		cam = c;
		if (!hooked && Application.isPlaying) Hook();
		c.enabled = Application.isPlaying && !hooked; // without the step the camera stays as the game has it
		if (c.enabled) cam = null;
	}

	/// <summary>For tests: as if a new frame begins.</summary>
	public static void NewFrame() { lastDrawn = -10; }

	/// <summary>After every LateUpdate, before the first camera: draws the picture when a camera of this frame shows a veil.</summary>
	public static void Frame()
	{
		PortView.Frame();
		PortWide.Frame();
		PortShaderCheck.Frame();
		PortScreenFormat.Frame();
		if (!cam || !cam.gameObject.activeInHierarchy) return;
		int n = Camera.GetAllCameras(Cameras());
		bool seen = false;
		for (int i = 0; i < n && !seen; i++) seen = list[i] != cam && Sees(list[i]);
		if (seen) Draw();
	}

	public static void Draw()
	{
		// The camera sees the veils too, with its own last picture on them. After a pause that would be an old one.
		if (Time.frameCount - lastDrawn > 1) cam.Render();
		cam.Render();
		lastDrawn = Time.frameCount;
		Drawn++;
	}

	private static Camera[] list = new Camera[16];
	private static Camera[] Cameras()
	{
		if (list.Length < Camera.allCamerasCount) list = new Camera[Camera.allCamerasCount + 8];
		return list;
	}

	// Its own step in Unity's frame, right after all LateUpdates (the game moves its cameras there). Not a component with a
	// late execution order: that order is kept in the game data, which is made from the player's PC files.
	public static void Hook()
	{
		if (hooked) return;
		PlayerLoopSystem loop = PlayerLoop.GetCurrentPlayerLoop();
		for (int i = 0; i < loop.subSystemList.Length; i++)
		{
			if (loop.subSystemList[i].type != typeof(UnityEngine.PlayerLoop.PreLateUpdate)) continue;
			var steps = new List<PlayerLoopSystem>(loop.subSystemList[i].subSystemList);
			steps.Add(new PlayerLoopSystem { type = typeof(PortEnemyCam), updateDelegate = Frame });
			loop.subSystemList[i].subSystemList = steps.ToArray();
			for (int k = 0; k < loop.subSystemList.Length; k++)
			{
				// for PortView: before anything else of the frame, and around every physics step
				bool early = loop.subSystemList[k].type == typeof(UnityEngine.PlayerLoop.EarlyUpdate), step = loop.subSystemList[k].type == typeof(UnityEngine.PlayerLoop.FixedUpdate);
				if (!early && !step) continue;
				var inner = new List<PlayerLoopSystem>(loop.subSystemList[k].subSystemList);
				inner.Insert(0, new PlayerLoopSystem { type = typeof(PortView), updateDelegate = early ? (PlayerLoopSystem.UpdateFunction)PortView.Back : PortView.BeforeStep });
				if (step) inner.Add(new PlayerLoopSystem { type = typeof(PortView), updateDelegate = PortView.AfterStep });
				loop.subSystemList[k].subSystemList = inner.ToArray();
			}
			PlayerLoop.SetPlayerLoop(loop);
			hooked = true;
			return;
		}
	}

	public static bool Sees(Camera c)
	{
		GeometryUtility.CalculateFrustumPlanes(c, planes);
		int mask = c.cullingMask;
		// A mirror shows what is outside the view, and layers this camera does not see: then any veil in the level counts.
		bool mirror = false;
		for (int i = 0; i < mirrors.Count && !mirror; i++) mirror = mirrors[i] && mirrors[i].enabled && mirrors[i].gameObject.activeInHierarchy && Inside(mirrors[i]);
		for (int i = 0; i < veils.Count; i++)
		{
			Renderer r = veils[i];
			if (!r || !r.enabled || !r.gameObject.activeInHierarchy) continue;
			if (mirror || (mask & 1 << r.gameObject.layer) != 0 && Inside(r)) return true;
		}
		return false;
	}

	private static bool Inside(Renderer r)
	{
		Bounds b = r.bounds;
		b.Expand(Margin * 2f);
		return GeometryUtility.TestPlanesAABB(planes, b);
	}
}
