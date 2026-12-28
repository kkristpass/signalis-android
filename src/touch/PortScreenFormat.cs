// SIGNALIS Android port - picture format of the main screen on phones that cannot draw into it.
// The game draws into the RenderTexture assets MainScreen and SubScreen, format RGBA16 UNorm. With OpenGL ES this needs
// an extension that some phones do not have (seen: OnePlus CPH2719, Mali-G615, driver r44p1): the texture is never
// made, and the whole game stays black (issue 4). Such phones get RGBA8 UNorm. It is limited to 0..1 like the game's own
// format, which a half float format is not, so glows and overlays look the same; only the finest steps are lost.
// Phones that know the format keep it. For a test on such a phone: "format8=true" in mobile.ini.
using UnityEngine;
using UnityEngine.Experimental.Rendering;
using UnityEngine.SceneManagement;

public static class PortScreenFormat
{
	private const GraphicsFormat Game = GraphicsFormat.R16G16B16A16_UNorm, Plain = GraphicsFormat.R8G8B8A8_UNorm;
	public static bool force;

	public static bool Needed { get { return force || !SystemInfo.IsFormatSupported(Game, FormatUsage.Render); } }

	[RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.BeforeSceneLoad)]
	private static void Begin()
	{
#if PORT_ANDROID && !UNITY_EDITOR
		PortMobile.Start(); // reads mobile.ini
		if (!Needed) return;
		Debug.Log("[PortScreenFormat] RGBA16 cannot be drawn on this phone, using RGBA8");
		SceneManager.sceneLoaded += (scene, mode) => Change(); // before the first picture of the scene
#endif
	}

	/// <summary>Changes every loaded screen texture in place, so cameras and materials keep pointing to it.</summary>
	public static int Change()
	{
		int n = 0;
		foreach (RenderTexture t in Resources.FindObjectsOfTypeAll<RenderTexture>())
		{
			if (t.graphicsFormat != Game) continue;
			t.Release();
			t.graphicsFormat = Plain;
			t.Create();
			n++;
		}
		return n;
	}
}
