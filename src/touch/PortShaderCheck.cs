// SIGNALIS Android port - finds the shader that crashes a phone's graphics driver (issue 3: "mali-compiler", SIGSEGV
// inside libGLES_mali.so at the moment the first 3D room is drawn; the crash itself does not name the shader).
// Runs only when the launcher asks for it ("check=true" in mobile.ini, written after the game ended with a crash). When a level
// is loaded, everything new is drawn alone, once, and its name is written to game.log before that. If the driver
// crashes, the last line of the log is the answer. Nothing in the level stays changed.
using System.Collections;
using System.Collections.Generic;
using UnityEngine;

public static class PortShaderCheck
{
	public static bool on;
	private static readonly HashSet<string> done = new HashSet<string>();
	private static Texture2D pixel;

	public static IEnumerator Run()
	{
		yield return null; // the rooms have switched themselves on or off
		int n = Now();
		if (n > 0) Debug.Log("[Check] all " + n + " fine");
	}

	/// <summary>Draws everything that was not drawn by a check before. Returns the number of drawings.</summary>
	public static int Now()
	{
		int n = 0;
		Camera main = PlayerState.cameraMain;
		if (!main || !main.targetTexture) return 0;
		var all = new List<Renderer>();
		foreach (Renderer r in Object.FindObjectsOfType<Renderer>())
			if (r.enabled && !r.forceRenderingOff && (main.cullingMask & 1 << r.gameObject.layer) != 0) all.Add(r);
		var effects = new List<MonoBehaviour>();
		foreach (MonoBehaviour m in main.GetComponents<MonoBehaviour>())
			if (m && m.enabled && m.GetType().GetMethod("OnRenderImage", (System.Reflection.BindingFlags)60) != null) effects.Add(m);
		Vector3 place = main.transform.position;
		foreach (Renderer r in all) r.forceRenderingOff = true;
		foreach (MonoBehaviour m in effects) m.enabled = false;
		try
		{
			n += Draw(main, "empty picture", "");
			foreach (Renderer r in all)
			{
				string what = Name(r);
				if (what.Length == 0 || done.Contains(what)) continue;
				r.forceRenderingOff = false;
				main.transform.position = r.bounds.center - main.transform.forward * Vector3.Dot(r.bounds.center - place, main.transform.forward);
				n += Draw(main, what, r.name);
				r.forceRenderingOff = true;
			}
			main.transform.position = place;
			foreach (MonoBehaviour m in effects)
			{
				m.enabled = true;
				n += Draw(main, "effect " + m.GetType().Name, "");
				m.enabled = false;
			}
		}
		finally
		{
			main.transform.position = place;
			foreach (Renderer r in all) if (r) r.forceRenderingOff = false;
			foreach (MonoBehaviour m in effects) if (m) m.enabled = true;
		}
		return n;
	}

	private static string Name(Renderer r)
	{
		string s = "";
		foreach (Material m in r.sharedMaterials)
			if (m && m.shader) s += (s.Length > 0 ? " + " : "") + m.shader.name + " {" + string.Join(" ", m.shaderKeywords) + "}";
		return s.Length == 0 ? s : r.GetType().Name + " " + s;
	}

	private static int Draw(Camera c, string what, string example)
	{
		if (!done.Add(what)) return 0;
		Debug.Log("[Check] " + what + (example.Length > 0 ? " (" + example + ")" : ""));
		c.Render();
		// Reading a pixel back waits until the driver has really made and used the shader.
		if (!pixel) pixel = new Texture2D(1, 1, TextureFormat.RGBA32, false);
		RenderTexture old = RenderTexture.active;
		RenderTexture.active = c.targetTexture;
		pixel.ReadPixels(new Rect(0, 0, 1, 1), 0, 0);
		RenderTexture.active = old;
		return 1;
	}
}
