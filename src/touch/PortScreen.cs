// SIGNALIS Android port - stand-in for Screen.SetResolution for the options menu.
// On PC the game picks a desktop resolution and fullscreen flag. On Android that call resizes the render surface:
// build #44 (first build with OptionsMenu) drew the whole game squashed into a thin strip, because SettingsFile is
// still a stub (resWidth/resHeight 0, so selectedRes stays 0 -> Screen.resolutions[0] with fullscreen from the
// stub). The phone keeps its native surface, so this is a no-op under PORT_ANDROID and the normal call elsewhere.
using UnityEngine;

public static class PortScreen
{
	public static void SetResolution(int width, int height, bool fullscreen)
	{
#if !PORT_ANDROID
		Screen.SetResolution(width, height, fullscreen);
#endif
	}

	public static void SetResolution(int width, int height, bool fullscreen, int preferredRefreshRate)
	{
#if !PORT_ANDROID
		Screen.SetResolution(width, height, fullscreen, preferredRefreshRate);
#endif
	}
}
