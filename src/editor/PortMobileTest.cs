// SIGNALIS Android port - checks PortMobile in the editor. Changes no scene and no asset.
// Unity.exe -batchmode -projectPath <proj> -buildTarget Android -executeMethod PortMobileTest.Run [-mobileOut <folder>]
using System;
using System.IO;
using System.Linq;
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;

public static class PortMobileTest
{
	static int bad;
	static string log = "";
	static void Is(string what, object got, object want)
	{
		bool ok = Equals(got, want);
		if (!ok) bad++;
		log += (ok ? "ok    " : "WRONG ") + what + (ok ? "" : ": " + got + " instead of " + want) + "\n";
	}

	public static void Run()
	{
		var a = Environment.GetCommandLineArgs();
		int at = Array.IndexOf(a, "-mobileOut");
		string dir = at > 0 ? a[at + 1] : "Temp";
		try
		{
			PortMobile.Read(new[] { "fps=true", "limit=30", "lines=720", "potato=true", "graphics=gles" });
			Is("read", PortMobile.showFps + " " + PortMobile.limit + " " + PortMobile.lines + " " + PortMobile.potato, "True 30 720 True");
			PortMobile.Read(new[] { "", "=", "fps", "limit=1", "lines=-5", "potato=yes" });
			Is("damaged file", PortMobile.showFps + " " + PortMobile.limit + " " + PortMobile.lines + " " + PortMobile.potato, "False 0 0 False");
			Is("Pixel 9a at 720", PortMobile.Size(2424, 1080, 720), new Vector2Int(1616, 720));
			Is("Pixel 9a at 360", PortMobile.Size(2424, 1080, 360), new Vector2Int(808, 360));
			Is("Galaxy A14 at 720", PortMobile.Size(2408, 1080, 720), new Vector2Int(1606, 720));
			Is("1440 screen at 1080", PortMobile.Size(3120, 1440, 1080), new Vector2Int(2340, 1080));
			Is("smaller screen stays", PortMobile.Size(1600, 720, 1080), new Vector2Int(1600, 720));
			Is("same stays", PortMobile.Size(1600, 720, 720), new Vector2Int(1600, 720));
			Is("full stays", PortMobile.Size(2424, 1080, 0), new Vector2Int(2424, 1080));
			Is("4:3 at 360 still fits the game", PortMobile.Size(1440, 1080, 360), new Vector2Int(640, 480));
			for (int i = 0; i < 31; i++) PortMobile.Count(1f / 60f);
			Is("frame rate text", PortMobile.Text, "60 FPS   17 ms");

			foreach (string level in new[] { "PEN_Wreck", "LOV_Reeducation", "MED_Medical", "RES_Residential" })
			{
				EditorSceneManager.OpenScene("Assets/Scenes/Levels/" + level + ".unity");
				var f = UnityEngine.Object.FindObjectOfType<FogMirrorManager>();
				Is(level + " has the fog list", f != null, true);
				if (!f) continue;
				bool fog = FogMirrorManager.fogEnabled, mirror = FogMirrorManager.mirrorsEnabled;
				FogMirrorManager.instance = f;
				int fogs = f.fogs.Count(g => g && g.activeSelf), ncl = UnityEngine.Object.FindObjectsOfType<PotatoModeManager>().Sum(p => p.NCLs.Count(n => n && n.gameObject.activeSelf));
				PortMobile.Read(new[] { "potato=true" });
				int vsync = QualitySettings.vSyncCount;
				PortMobile.Update();
				Is(level + " fog off (" + fogs + " before)", f.fogs.Count(g => g && g.activeSelf), 0);
				Is(level + " mirrors off (" + f.mirrors.Count + ")", f.mirrors.Count(m => m && m.enabled), 0);
				Is(level + " extra lights off (" + ncl + " before)", UnityEngine.Object.FindObjectsOfType<PotatoModeManager>().Sum(p => p.NCLs.Count(n => n && n.gameObject.activeSelf)), 0);
				Is(level + " player's options untouched", FogMirrorManager.fogEnabled == fog && FogMirrorManager.mirrorsEnabled == mirror && QualitySettings.vSyncCount == vsync, true);
			}
			int v = QualitySettings.vSyncCount, t = Application.targetFrameRate;
			PortMobile.Read(new[] { "limit=30" });
			QualitySettings.vSyncCount = 1; PortMobile.Update();
			Is("limit 30 wins over vertical sync", QualitySettings.vSyncCount + " " + Application.targetFrameRate, "0 30");
			QualitySettings.vSyncCount = v; Application.targetFrameRate = t;
		}
		catch (Exception e) { bad++; log += e + "\n"; }
		log += bad == 0 ? "ALL OK\n" : bad + " WRONG\n";
		Directory.CreateDirectory(dir);
		File.WriteAllText(Path.Combine(dir, "mobile-test.txt"), log);
		EditorApplication.Exit(bad == 0 ? 0 : 1);
	}
}
