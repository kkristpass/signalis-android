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

	static readonly Vector2 Screen1 = new Vector2(2424, 1080);
	static readonly Rect Safe = new Rect(80, 0, 2264, 1080);
	static float time;
	static void Step(PortTouch.Mode m, params PortTouch.Finger[] f)
	{
		time += 0.02f;
		PortTouch.Step(new System.Collections.Generic.List<PortTouch.Finger>(f), Screen1, Safe, m, true, true, false, 1, false, false, false, time);
	}
	static string Find(string label)
	{
		foreach (var b in PortTouch.Buttons) if (b.label == label) return Mathf.RoundToInt(b.center.x) + " " + Mathf.RoundToInt(b.center.y) + " " + Mathf.RoundToInt(b.radius);
		return "-";
	}
	static string Pad(int action, int layout)
	{
		return string.Join(" ", PortControls.Bindings(layout).Where(b => b.action == action && b.type == 1).Select(b => b.element).OrderBy(x => x));
	}

	static void Controls(string[] args)
	{
		PortControls.Read(new string[0]); PortTouch.ResetAll(); Step(PortTouch.Mode.Play);
		int at = Array.IndexOf(args, "-normal");
		if (at > 0) foreach (string row in File.ReadAllLines(args[at + 1]))
		{
			string[] v = row.Split(' ');
			if (v[0] == "pad") { Is("app and game: action " + v[1] + " layout " + v[2], Pad(int.Parse(v[1]), int.Parse(v[2])), string.Join(" ", v.Skip(3))); continue; }
			var c = System.Globalization.CultureInfo.InvariantCulture;
			float x = float.Parse(v[2], c) * 1080, y = float.Parse(v[3], c) * 1080, r = float.Parse(v[4], c) * 1080;
			Is("app and game: " + v[0], Find(v[0]), Mathf.RoundToInt(v[1] == "R" ? Safe.xMax - x : Safe.xMin + x) + " " + Mathf.RoundToInt(y) + " " + Mathf.RoundToInt(r));
		}
		string aim = Find("AIM"), menu = Pad(3, 0) + "," + Pad(4, 0), stick = PortControls.Bindings(0).Count(b => b.type == 0).ToString();
		PortControls.Read(new[] { "alpha=60", "pad.9=7", "pad.2=19", "pad.3=5", "pad.7=0", "touch.FIRE=L,0.5000,0.2500,0.1200,0,30", "touch.TOOL=R,0.1100,0.6400,0.0600,0,7", "touch.MAP=R,0.2500,0.9000,0.0600,1", "touch.USE=R,NaN,1,1,0", "touch.BAG=R,3.0,0.5,0.06,0" });
		PortTouch.ResetAll(); Step(PortTouch.Mode.Play);
		Is("moved button", Find("FIRE"), "620 270 130"); Is("hidden button", Find("MAP"), "-"); Is("others stay", Find("AIM"), aim); Is("wrong line gives the normal place", Find("USE") != "-", true); Is("too far away stays on the screen", Find("BAG"), "80 540 65");
		Is("strength", PortControls.Alpha, 0.6f);
		Is("own strength of one button", string.Join(" ", new[] { "FIRE", "AIM", "TOOL" }.Select(l => Mathf.RoundToInt(100 * PortTouch.Buttons.First(b => b.label == l).alpha))), "30 60 60");
		Step(PortTouch.Mode.Play, new PortTouch.Finger(1, new Vector2(620, 270), true)); Is("moved FIRE shoots, on the walking side", PortTouch.Held(9) + " " + PortTouch.Move, "True " + Vector2.zero); Step(PortTouch.Mode.Play);
		Step(PortTouch.Mode.Inventory); Is("the map button of the bag screen stays", Find("MAP") != "-", true);
		Is("shoot on X", Pad(9, 0), "7"); Is("use on the cross", Pad(2, 1), "19"); Is("in all three layouts", Pad(9, 2), "7"); Is("menus keep their buttons", Pad(3, 0) + "," + Pad(4, 0), menu); Is("run cannot go on a stick", Pad(7, 0), "5 13"); Is("sticks stay", PortControls.Bindings(0).Count(b => b.type == 0).ToString(), stick);
		PortControls.Read(new string[0]); PortTouch.ResetAll(); Is("back to normal", Pad(9, 0), "4 13");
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
			PortMobile.Read(new[] { "wide=true" }); Is("wide on", PortWide.on, true); PortMobile.Read(new[] { "wide=1" }); Is("wide off", PortWide.on, false);
			PortMobile.Read(new[] { "skipintro=true" }); Is("skip intro on", PortMobile.skipIntro, true); PortMobile.Read(new string[0]); Is("skip intro off", PortMobile.skipIntro, false);
			PortMobile.Read(new[] { "autoaim=true" }); Is("auto aim on", PortAutoAim.on, true); PortMobile.Read(new string[0]); Is("auto aim off", PortAutoAim.on, false);
			PortMobile.Read(new[] { "view=shoulder", "viewspeed=fast" }); Is("camera shoulder", PortView.view, PortView.View.Shoulder); Is("look speed fast", PortView.speed, 1.6f); PortMobile.Read(new[] { "view=first", "viewspeed=slow" }); Is("camera first", PortView.view, PortView.View.First); Is("look speed slow", PortView.speed, 0.6f);
			PortMobile.Read(new[] { "view=evil", "viewspeed=evil" }); Is("camera unknown", PortView.view, PortView.View.Off); Is("look speed unknown", PortView.speed, 1f); PortMobile.Read(new[] { "viewspeed=135" }); Is("look speed 135", PortView.speed, 1.35f); foreach (string bad in new[] { "19", "301", "-50", "1.5", "99999999999" }) { PortMobile.Read(new[] { "viewspeed=" + bad }); Is("look speed " + bad, PortView.speed, 1f); }
			PortMobile.Read(new[] { "wide=true", "limit=30", "view=off" }); PortMobile.Again(new[] { "wide=false", "limit=60", "view=first", "viewspeed=60", "autoaim=true", "fps=true", "=", "" }); Is("changed while the game runs", PortView.view + " " + PortView.speed + " " + PortAutoAim.on + " " + PortMobile.showFps, "First 0.6 True True"); Is("the others wait for the next start", PortWide.on + " " + PortMobile.limit, "True 30"); PortMobile.Read(new string[0]); Is("camera off", PortView.view, PortView.View.Off); Is("look speed normal", PortView.speed, 1f);
			Is("wide Pixel 9a", PortWide.Fit(2424, 1080, true), 808); Is("wide Pixel 9a at 720", PortWide.Fit(1616, 720, true), 808); Is("wide 1440 screen", PortWide.Fit(3120, 1440, true), 780);
			Is("wide 16:9", PortWide.Fit(1920, 1080, true), 640); Is("wide 4:3", PortWide.Fit(1440, 1080, true), 720); Is("wide limit", PortWide.Fit(3000, 1080, true), 864); Is("wide no screen", PortWide.Fit(0, 0, true), 640);
			for (int i = 0; i < 31; i++) PortMobile.Count(1f / 60f);
			Is("frame rate text", PortMobile.Text, "60 FPS   17 ms");

			Controls(a);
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
