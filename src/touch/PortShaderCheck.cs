// SIGNALIS Android port - finds the shader that crashes a phone's graphics driver (issue 3: "mali-compiler", SIGSEGV
// inside libGLES_mali.so at the moment the first 3D room is drawn; the crash itself does not name the shader).
// Runs only when the launcher asks for it ("check=true" in mobile.ini, written after the game ended with a crash).
// It works at the moment the main camera is switched on in a level, after all scripts and before the first picture, so
// everything is as in the picture that crashes. Each step is written to game.log before it is drawn: if the driver
// crashes, the last line of the log is the answer. Steps:
//   1. nothing, then every screen effect alone
//   2. every kind of object (material, keywords, light map, shadows) without light, then with one light of each kind in the room
//   3. the real picture, one object more each time
//   4. every other camera of this frame
// The first version (0.3.2) drew each material once with the lights it had by chance, and found nothing.
using System.Collections.Generic;
using UnityEngine;

public static class PortShaderCheck
{
	public static bool on;
	private static readonly HashSet<string> done = new HashSet<string>();
	private static Texture2D pixel;
	private static Camera last;

	/// <summary>Called by PortEnemyCam's step of the frame: after LateUpdate, before the first camera.</summary>
	public static void Frame()
	{
		if (!on) return;
		Camera main = PlayerState.cameraMain;
		if (!main || !main.enabled || !main.gameObject.activeInHierarchy || main == last) return;
		last = main;
		string scene = UnityEngine.SceneManagement.SceneManager.GetActiveScene().name;
		Debug.Log("[Check] start " + scene);
		int n = 0;
		try { n = Now(main); }
		catch (System.Exception e) { Debug.LogException(e); }
		Debug.Log("[Check] all " + n + " fine, " + scene);
	}

	/// <summary>Draws everything of the picture of this camera step by step. Returns the number of drawings.</summary>
	public static int Now(Camera main)
	{
		if (!main || !main.targetTexture) return 0;
		int n = 0;
		done.Clear();
		var all = new List<Renderer>();
		foreach (Renderer r in Object.FindObjectsOfType<Renderer>())
			if (r.enabled && !r.forceRenderingOff && (main.cullingMask & 1 << r.gameObject.layer) != 0) all.Add(r);
		var lights = new List<Light>();
		foreach (Light l in Object.FindObjectsOfType<Light>()) if (l.enabled) lights.Add(l);
		var effects = new List<MonoBehaviour>();
		foreach (MonoBehaviour m in main.GetComponents<MonoBehaviour>())
			if (m && m.enabled && m.GetType().GetMethod("OnRenderImage", (System.Reflection.BindingFlags)60) != null) effects.Add(m);
		var kinds = new Dictionary<string, Light>();
		foreach (Light l in lights) { string k = Kind(l); if (!kinds.ContainsKey(k)) kinds[k] = l; }

		Vector3 place = main.transform.position, local = main.transform.localPosition; // the local one comes back without rounding
		GameObject lamp = null;
		foreach (Renderer r in all) r.forceRenderingOff = true;
		foreach (MonoBehaviour m in effects) m.enabled = false;
		foreach (Light l in lights) l.enabled = false;
		try
		{
			// 1. effects
			n += Draw(main, "nothing");
			foreach (MonoBehaviour m in effects)
			{
				m.enabled = true;
				n += Draw(main, "effect " + m.GetType().Name);
				m.enabled = false;
			}
			// 2. every kind of object with every kind of light
			var one = new Dictionary<string, Renderer>();
			foreach (Renderer r in all) { string k = Kind(r); if (k.Length > 0 && !one.ContainsKey(k)) one[k] = r; }
			lamp = new GameObject("PortShaderCheck lamp");
			foreach (var o in one)
			{
				Renderer r = o.Value;
				ParticleSystem ps = r.GetComponent<ParticleSystem>();
				bool made = ps && ps.particleCount == 0;
				if (made) ps.Emit(3); // without particles nothing would be drawn
				Bounds b = r.bounds;
				Vector3 forward = main.transform.forward;
				main.transform.position = b.center - forward * Vector3.Dot(b.center - place, forward);
				r.forceRenderingOff = false;
				n += Draw(main, o.Key + " (" + r.name + ") no light");
				foreach (var k in kinds)
				{
					Light l = lamp.GetComponent<Light>();
					if (l) Object.DestroyImmediate(l);
					l = lamp.AddComponent<Light>();
					Light from = k.Value;
					l.type = from.type; l.shadows = from.shadows; l.cookie = from.cookie; l.renderMode = from.renderMode; l.cullingMask = from.cullingMask;
					l.color = from.color; l.intensity = 1f; l.spotAngle = 80f; l.range = b.extents.magnitude * 4f + 30f; l.shadowBias = from.shadowBias; l.shadowStrength = from.shadowStrength;
					lamp.transform.position = b.center - forward * (b.extents.magnitude + 5f);
					lamp.transform.rotation = Quaternion.LookRotation(forward);
					n += Draw(main, o.Key + " (" + r.name + ") light " + k.Key);
				}
				Light rest = lamp.GetComponent<Light>();
				if (rest) Object.DestroyImmediate(rest);
				r.forceRenderingOff = true;
				if (made) ps.Clear();
			}
			main.transform.localPosition = local;
			// 3. the real picture, growing
			foreach (Light l in lights) l.enabled = true;
			n += Draw(main, "room: lights only");
			Plane[] planes = GeometryUtility.CalculateFrustumPlanes(main);
			foreach (Renderer r in all)
			{
				if (!r) continue;
				r.forceRenderingOff = false;
				Bounds b = r.bounds;
				b.Expand(20f); // shadows of objects beside the view count too
				if (GeometryUtility.TestPlanesAABB(planes, b)) n += Draw(main, "room + " + r.name + " " + Kind(r));
			}
			foreach (MonoBehaviour m in effects)
			{
				m.enabled = true;
				n += Draw(main, "room with effect " + m.GetType().Name);
			}
			// 4. the other cameras
			foreach (Camera c in Camera.allCameras)
				if (c != main && c.targetTexture) n += Draw(c, "camera " + c.name + " " + c.targetTexture.name);
		}
		finally
		{
			main.transform.localPosition = local;
			if (lamp) Object.DestroyImmediate(lamp);
			foreach (Renderer r in all) if (r) r.forceRenderingOff = false;
			foreach (Light l in lights) if (l) l.enabled = true;
			foreach (MonoBehaviour m in effects) if (m) m.enabled = true;
		}
		return n;
	}

	private static string Kind(Light l)
	{
		return l.type + (l.shadows != LightShadows.None ? " shadow" + l.shadows : "") + (l.cookie ? " cookie" : "") + (l.renderMode != LightRenderMode.Auto ? " " + l.renderMode : "");
	}

	private static string Kind(Renderer r)
	{
		string s = "";
		foreach (Material m in r.sharedMaterials)
			if (m && m.shader) s += (s.Length > 0 ? " + " : "") + m.shader.name + " {" + string.Join(" ", m.shaderKeywords) + "}";
		if (s.Length == 0) return s;
		return r.GetType().Name + " " + s + (r.lightmapIndex >= 0 && r.lightmapIndex < 65534 ? " lightmap" : "") + (r.receiveShadows ? "" : " noshadow");
	}

	private static int Draw(Camera c, string what)
	{
		if (!done.Add(what)) return 0;
		Debug.Log("[Check] " + what);
		c.Render();
		// Reading a pixel back waits until the driver has really made and used the shaders.
		if (!pixel) pixel = new Texture2D(1, 1, TextureFormat.RGBA32, false);
		RenderTexture old = RenderTexture.active;
		RenderTexture.active = c.targetTexture;
		pixel.ReadPixels(new Rect(0, 0, 1, 1), 0, 0);
		RenderTexture.active = old;
		return 1;
	}
}
