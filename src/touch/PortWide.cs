// SIGNALIS Android port - picture as wide as the phone ("wide=true" in mobile.ini).
// The game draws 640x360 (16:9) into the RenderTexture MainScreen; phones are wider and show black bars at the sides.
// Here MainScreen, UI Overlay and Enemy FX get as many columns as fit the screen; the height, the pixel size and the
// middle of the picture stay as they are. The idea and the list of things to correct come from SignalisFix by Lyall
// (https://github.com/Lyall/SignalisFix, MIT License, Copyright (c) 2022 Lyall); the code is the port's own.
// Unlike there, only what is played gets wide: the rooms and the close-up views (EventScreen3DCam). Cutscenes (also the 3D
// ones: their painted backgrounds end), the inventory, the death screen and the photo mode keep the game's own shape.
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.SceneManagement;

public static class PortWide
{
	public const int Game = 640, Most = 864; // at most 21.6:9
	public static bool on;
	/// <summary>For tests: a screen size to use instead of the real one.</summary>
	public static Vector2 screen;
	/// <summary>Columns of the picture now.</summary>
	public static int Width = Game;
	/// <summary>Why the picture is wide or not (for tests and the log).</summary>
	public static string Why = "";

	private static Camera[] list = new Camera[16];
	private static RenderTexture main;
	private static Camera viewOf;
	private static EventScreen3DCam view;
	private static readonly List<KeyValuePair<Transform, Vector3>> shades = new List<KeyValuePair<Transform, Vector3>>();
	private static readonly Dictionary<Transform, Vector3> sizes = new Dictionary<Transform, Vector3>();
	private static Scene shadesOf;
	private static float widened = 1f, nextLook;
	private static BlackBars barsOf;
	private static Vector2 barTop, barBottom;
	private static Scene scene;

	/// <summary>Columns that fit a screen of this size when nothing else limits them.</summary>
	public static int Fit(float w, float h, bool wholePixels)
	{
		if (w <= 0f || h <= 0f) return Game;
		float scale = wholePixels ? Mathf.Max(1f, Mathf.Floor(Mathf.Min(w / Game, h / 360f))) : Mathf.Min(w / Game, h / 360f);
		return Mathf.Clamp(Mathf.CeilToInt(w / scale / 2f - 0.001f) * 2, Game, Most);
	}

	/// <summary>Every frame after all LateUpdates, before the first camera draws.</summary>
	public static void Frame()
	{
		if (!on && Width == Game) return;
		if (SceneManager.GetActiveScene() != scene) { scene = SceneManager.GetActiveScene(); barsOf = null; }
		int want = Game;
		if (on && Wide())
		{
			Vector2 s = screen.x > 0f ? screen : new Vector2(Screen.width, Screen.height);
			want = Fit(s.x, s.y, ScalingManager.scalingType == ScalingManager.ScalingType.pixelPerfect);
		}
		if (want != Width || main && main.width != want) Change(want);
		Overlays();
	}

	/// <summary>True when what is on the screen is a room or a close-up view.</summary>
	private static bool Wide()
	{
		if (list.Length < Camera.allCamerasCount) list = new Camera[Camera.allCamerasCount + 8];
		int n = Camera.GetAllCameras(list);
		Camera top = null, flat = null;
		for (int i = 0; i < n; i++)
		{
			Camera c = list[i];
			list[i] = null;
			RenderTexture t = c.targetTexture;
			if (!t || t.name != "MainScreen") continue;
			main = t;
			if (c.clearFlags == CameraClearFlags.Skybox || c.clearFlags == CameraClearFlags.SolidColor)
			{
				if (!top || c.depth >= top.depth) top = c;
			}
			// something flat over the picture: the death screen, or a part of a cutscene. The other menus are centred, and cameras that see nothing (mask 0) only add an effect
			else if (c.orthographic && (c.name.StartsWith("Game Over") || !Menus(c.transform) && c.cullingMask != 0) && (!flat || c.depth > flat.depth)) flat = c;
		}
		if (!top) { Why = "no camera"; return false; }
		// the main menu shows Elster's eye, a 3D scene that goes on at the sides; its texts are centred
		if (MainMenu && !top.orthographic) { Why = "wide " + top.name; return true; }
		if (EideticModule.fotoMode) { Why = "photo mode"; return false; }
		if (flat && flat.depth > top.depth) { Why = "flat " + flat.name + " over " + top.name; return false; }
		if (top != PlayerState.cameraMain)
		{
			if (top != viewOf) { viewOf = top; view = top.GetComponent<EventScreen3DCam>(); }
			if (!view) { Why = "cutscene " + top.name; return false; }
		}
		Why = "wide " + top.name;
		return true;
	}

	private static bool MainMenu { get { return scene.name == "MainMenu" || scene.name == "DeadMenu"; } }

	private static bool Menus(Transform t)
	{
		if (MainMenu) return true;
		for (; t; t = t.parent) if (t.name == "UI" || t.name == "UI(Clone)") return true;
		return false;
	}

	private static void Change(int width)
	{
		Width = width;
		foreach (RenderTexture t in Resources.FindObjectsOfTypeAll<RenderTexture>())
		{
			if (t.name != "MainScreen" && t.name != "UI Overlay" && t.name != "Enemy FX" || t.width == width) continue;
			t.Release();
			t.width = width;
			t.Create();
		}
		foreach (Camera c in Resources.FindObjectsOfTypeAll<Camera>())
			if (c.targetTexture && c.targetTexture.width == width && c.targetTexture.height == 360 && c.gameObject.scene.IsValid()) c.ResetAspect();
		foreach (ScalePPCamera s in Object.FindObjectsOfType<ScalePPCamera>()) s.Fit(); // it ran before this step
		Debug.Log("[PortWide] " + width + "x360, " + Why);
	}

	/// <summary>Things over the picture that are exactly as wide as the game's own: cutscene bars, the menu layer and its shades, the flashes of the radio enemies.</summary>
	private static void Overlays()
	{
		float k = Width / (float)Game;
		BlackBars b = BlackBars.instance;
		if (b && b.barTop && b.barBottom)
		{
			if (b != barsOf) { barsOf = b; barTop = b.barTop.sizeDelta; barBottom = b.barBottom.sizeDelta; }
			Vector2 a = new Vector2(barTop.x * k, barTop.y);
			if (b.barTop.sizeDelta != a) { b.barTop.sizeDelta = a; b.barBottom.sizeDelta = new Vector2(barBottom.x * k, barBottom.y); }
		}
		// the pages of the main menu are loaded a little later than the menu itself
		bool again = MainMenu && Time.unscaledTime >= nextLook;
		if (shadesOf != scene || again)
		{
			nextLook = Time.unscaledTime + 0.5f;
			int had = shadesOf == scene ? shades.Count : -1;
			shadesOf = scene; shades.Clear(); widened = 1f;
			Collect();
			if (shades.Count != had) Debug.Log("[PortWide] full-width sprites " + shades.Count);
		}
		if (widened == k) return;
		widened = k;
		foreach (var s in shades) if (s.Key) s.Key.localScale = new Vector3(s.Value.x * k, s.Value.y, s.Value.z);
	}

	/// <summary>The full-width sprites of the menus and of the radio enemies, with their own size.</summary>
	private static void Collect()
	{
		var found = new HashSet<Transform>();
		foreach (SpriteRenderer r in Object.FindObjectsOfType<SpriteRenderer>(true))
			if (r.sprite && (r.sprite.name == "BlackPixel" || r.sprite.name == "WhitePixel") && Menus(r.transform)) Add(found, r);
		// the plane that lays the texture UI Overlay (texts, status, menus) over the picture
		foreach (MeshRenderer r in Object.FindObjectsOfType<MeshRenderer>(true))
			if (r.name == "UI_overlay" && Menus(r.transform)) found.Add(r.transform);
		foreach (KolibriManager m in Object.FindObjectsOfType<KolibriManager>(true))
		{
			Add(found, m.overlay);
			Add(found, m.overlay2);
			foreach (GameObject g in m.GlitchObjects) if (g) foreach (SpriteRenderer r in g.GetComponentsInChildren<SpriteRenderer>(true)) Add(found, r);
		}
		foreach (Transform t in found)
		{
			bool inside = false; // of another one that gets wider
			for (Transform p = t.parent; p && !inside; p = p.parent) inside = found.Contains(p);
			if (inside) continue;
			// the menus stay loaded between levels: their size now may already be a wide one
			Vector3 own;
			if (!sizes.TryGetValue(t, out own)) sizes[t] = own = t.localScale;
			shades.Add(new KeyValuePair<Transform, Vector3>(t, own));
			t.localScale = own;
		}
	}

	private static void Add(HashSet<Transform> found, SpriteRenderer r)
	{
		if (!r || !r.sprite) return;
		float w = r.sprite.bounds.size.x * Mathf.Abs(r.transform.lossyScale.x);
		if (sizes.ContainsKey(r.transform) || w > 63.5f && w < 70.5f) found.Add(r.transform);
	}

	/// <summary>The cursor of close-up views moves over the middle 640 columns, where the game draws it.</summary>
	public static Vector2 Cursor(Vector2 view)
	{
		return new Vector2(0.5f + (view.x - 0.5f) * Game / Width, view.y);
	}
}
