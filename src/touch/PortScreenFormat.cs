// SIGNALIS Android port - picture format of the main screen on phones that cannot draw into it.
// The game draws into the RenderTexture assets MainScreen and SubScreen, format RGBA16 UNorm. With OpenGL ES this needs
// an extension that some phones do not have (seen: OnePlus CPH2719, Mali-G615, driver r44p1): the texture is never
// made, and the whole game stays black (issue 4). Such phones get RGBA8 UNorm. It is limited to 0..1 like the game's own
// format, which a half float format is not, so glows and overlays look the same; only the finest steps are lost.
// Phones that know the format keep it. For a test on such a phone: "format8=true" in mobile.ini.
// The textures are found by name: where the format is not known, Unity may give them another one (the log says "None"),
// and looking for RGBA16 found nothing there (0.3.2 stayed black).
using UnityEngine;
using UnityEngine.Experimental.Rendering;
using UnityEngine.SceneManagement;

public static class PortScreenFormat
{
	private const GraphicsFormat Game = GraphicsFormat.R16G16B16A16_UNorm, Plain = GraphicsFormat.R8G8B8A8_UNorm;
	public static bool force;
	private static bool active;
	private static float next;
	private static int looks;
	private static Texture2D pixels;

	public static bool Needed { get { return force || !SystemInfo.IsFormatSupported(Game, FormatUsage.Render); } }

	[RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.BeforeSceneLoad)]
	private static void Begin()
	{
#if PORT_ANDROID && !UNITY_EDITOR
		PortMobile.Start(); // reads mobile.ini
		if (!Needed) return;
		active = true;
		Debug.Log("[PortScreenFormat] RGBA16 cannot be drawn on this phone, using RGBA8");
		SceneManager.sceneLoaded += (scene, mode) => Change(); // before the first picture of the scene
#endif
	}

	private static bool IsScreen(RenderTexture t)
	{
		return t.graphicsFormat == Game || t.name == "MainScreen" || t.name == "SubScreen";
	}

	/// <summary>Changes every loaded screen texture in place, so cameras and materials keep pointing to it.</summary>
	public static int Change()
	{
		int n = 0;
		foreach (RenderTexture t in Resources.FindObjectsOfTypeAll<RenderTexture>())
		{
			if (!IsScreen(t) || t.graphicsFormat == Plain && t.IsCreated()) continue;
			GraphicsFormat before = t.graphicsFormat;
			t.Release();
			t.graphicsFormat = Plain;
			bool made = t.Create();
			Debug.Log("[PortScreenFormat] " + t.name + " " + t.width + "x" + t.height + " depth " + t.depth + ": " + before + " -> " + t.graphicsFormat + (made ? "" : ", NOT MADE"));
			n++;
		}
		return n;
	}

	/// <summary>Only on such phones: says every few seconds how bright the screen texture and the phone's picture are, for the report.</summary>
	public static void Frame()
	{
		if (!active || looks > 40 || Time.unscaledTime < next) return;
		next = Time.unscaledTime + 3f;
		looks++;
		Change(); // a texture that was loaded later
		string s = "[PortScreenFormat]";
		foreach (RenderTexture t in Resources.FindObjectsOfTypeAll<RenderTexture>())
			if (t.name == "MainScreen" || t.name == "UI Overlay" || t.name == "SubScreen") s += " " + t.name + " " + (t.IsCreated() ? Bright(t) : "not made");
		foreach (Camera c in Camera.allCameras) s += " | " + c.name + " -> " + (c.targetTexture ? c.targetTexture.name : "phone");
		Debug.Log(s);
	}

	private static string Bright(RenderTexture t)
	{
		RenderTexture small = RenderTexture.GetTemporary(8, 8, 0, Plain), old = RenderTexture.active;
		Graphics.Blit(t, small);
		if (!pixels) pixels = new Texture2D(8, 8, TextureFormat.RGBA32, false);
		RenderTexture.active = small;
		pixels.ReadPixels(new Rect(0, 0, 8, 8), 0, 0);
		RenderTexture.active = old;
		RenderTexture.ReleaseTemporary(small);
		int sum = 0, most = 0;
		foreach (Color32 c in pixels.GetPixels32()) { int v = Mathf.Max(c.r, Mathf.Max(c.g, c.b)); sum += v; most = Mathf.Max(most, v); }
		return sum / 64 + "/" + most;
	}
}
