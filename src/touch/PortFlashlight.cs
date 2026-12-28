// SIGNALIS Android port - the same flashlight for less work.
// The lamp's light in the game is a point light with hard shadows, so Unity draws the room for all six sides of a shadow
// cube. But its cube cookie (FlashLegacyCube) is black on five sides: only the forward one has light. Here the lamp is
// a spot light of 90 degrees with exactly that side as its cookie, so only the side that can be seen is drawn. Position,
// range, colour, strength and the fading over the distance stay as the game has them. "oldlamp=true" in mobile.ini keeps the original.
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.SceneManagement;

public static class PortFlashlight
{
	public static bool old;
	public static bool flip = true; // false only in the test
	public static Texture2D side;

	[RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.BeforeSceneLoad)]
	private static void Begin()
	{
#if PORT_ANDROID && !UNITY_EDITOR
		PortMobile.Start(); // reads mobile.ini
		if (old) return;
		SceneManager.sceneLoaded += (scene, mode) =>
		{
			int n = Change();
			if (n > 0) Debug.Log("[PortFlashlight] " + n + " lamp(s) changed");
		};
#endif
	}

	/// <summary>Changes the lamps of all loaded scenes, also while they are switched off. Returns how many.</summary>
	public static int Change()
	{
		int n = 0;
		foreach (Light l in Resources.FindObjectsOfTypeAll<Light>())
		{
			if (l.type != LightType.Point || !l.cookie || l.cookie.name != "FlashLegacyCube" || !l.gameObject.scene.IsValid()) continue;
			if (!side && !Make(l.cookie as Cubemap)) return n; // the original lamp stays
			l.cookie = null; // a cube does not fit a spot light
			l.type = LightType.Spot;
			l.spotAngle = 90f; // one side of a cube
			l.shadowCustomResolution = 1024; // as one side of the shadow cube
			l.cookie = side;
			n++;
		}
		return n;
	}

	private static bool Make(Cubemap cube)
	{
		if (!cube || (SystemInfo.copyTextureSupport & CopyTextureSupport.DifferentTypes) == 0) return false;
		side = new Texture2D(cube.width, cube.width, cube.format, false, true) { name = "FlashLegacyCube forward", wrapMode = TextureWrapMode.Clamp, filterMode = cube.filterMode, hideFlags = HideFlags.DontSave };
		// the rows of a cube side go the other way than those of a normal texture
		int w = cube.width;
		for (int y = 0; y < w; y++) Graphics.CopyTexture(cube, (int)CubemapFace.PositiveZ, 0, 0, flip ? w - 1 - y : y, w, 1, side, 0, 0, 0, y);
		return true;
	}
}
