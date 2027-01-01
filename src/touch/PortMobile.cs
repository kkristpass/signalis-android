// SIGNALIS Android port - the "Mobile settings" of the launcher, applied in the game.
// The launcher writes mobile.ini (key=value) into the app's files folder before the game starts:
//   fps=true            small frame rate display
//   limit=0|30|60       highest frame rate, 0 = as the game sets it
//   lines=0|1080|720|360  height of the picture the phone draws, 0 = full. Multiples of 360 keep the game's pixels even
//   check=true          written after a crash: PortShaderCheck names the shader that crashes the driver
//   format8=true        for tests: PortScreenFormat as on a phone that needs it
//   oldlamp=true        for tests: the flashlight as the PC game has it, see PortFlashlight
//   wide=true           picture as wide as the phone instead of 16:9, see PortWide
//   autoaim=true        the aim stick points at the nearest enemy, see PortAutoAim
//   view=first|shoulder  the rooms through Elster's eyes or over her shoulder, see PortView
//   viewspeed=20..300  how fast the view turns there, in percent (an older version wrote slow, normal or fast)
//   skipintro=true      no logos at the start, see OpeningCards
//   potato=true         the game's own Low-Performance GPU mode, and no fog, mirrors and small extra lights
// It also writes game.log (this start) and game.old.log (the start before), for problem reports, and keeps the last log
// of each graphics driver in game.gles.log and game.vulkan.log.
// Called by PortHud. Nothing here is written to the player's saves or settings.ini.
using System;
using System.Collections.Generic;
using System.IO;
using UnityEngine;
using UnityEngine.SceneManagement;

public static class PortMobile
{
	public static bool showFps, potato, skipIntro;
	public static int limit, lines;

	const int MaxLog = 700 * 1024, MaxSame = 20;
	static bool _started, _sized;
	static StreamWriter _log;
	static int _written, _repeats;
	static string _last;
	static readonly Dictionary<string, int> _seen = new Dictionary<string, int>();
	static readonly object _lock = new object();
	static float _time, _worst;
	static int _frames;
	static string _text = "";
	static GUIStyle _style;
	static FogMirrorManager _done;

	public static void Read(string[] rows)
	{
		showFps = potato = skipIntro = PortWide.on = PortAutoAim.on = false; PortView.view = PortView.View.Off; PortView.speed = 1f; limit = lines = 0;
		foreach (string row in rows)
		{
			int at = row.IndexOf('=');
			if (at < 1) continue;
			string key = row.Substring(0, at).Trim(), value = row.Substring(at + 1).Trim();
			int n;
			if (Live(key, value)) continue;
			if (key == "check") PortShaderCheck.on = value == "true";
			else if (key == "format8") PortScreenFormat.force = value == "true";
			else if (key == "oldlamp") PortFlashlight.old = value == "true";
			else if (key == "skipintro") skipIntro = value == "true";
			else if (key == "wide") PortWide.on = value == "true";
			else if (key == "potato") potato = value == "true";
			else if (key == "limit" && int.TryParse(value, out n) && (n == 30 || n == 60)) limit = n;
			else if (key == "lines" && int.TryParse(value, out n) && (n == 360 || n == 720 || n == 1080)) lines = n;
		}
	}

	/// <summary>The settings that can change while the game runs.</summary>
	static bool Live(string key, string value)
	{
		int n;
		if (key == "fps") showFps = value == "true";
		else if (key == "autoaim") PortAutoAim.on = value == "true";
		else if (key == "view") PortView.view = value == "first" ? PortView.View.First : value == "shoulder" ? PortView.View.Shoulder : PortView.View.Off;
		else if (key == "viewspeed") PortView.speed = value == "slow" ? 0.6f : value == "fast" ? 1.6f : int.TryParse(value, out n) && n >= 20 && n <= 300 ? n / 100f : 1f;
		else return false;
		return true;
	}

	static string Now { get { return "fps=" + showFps + " autoaim=" + PortAutoAim.on + " view=" + PortView.view + " viewspeed=" + Mathf.RoundToInt(PortView.speed * 100f); } }

	/// <summary>The player went to the launcher while the game was running and came back: take over what he changed there.</summary>
	public static void Again(string[] rows)
	{
		string was = Now;
		foreach (string row in rows)
		{
			int at = row.IndexOf('=');
			if (at > 0) Live(row.Substring(0, at).Trim(), row.Substring(at + 1).Trim());
		}
		if (Now != was) Debug.Log("[PortMobile] changed: " + Now);
	}

	static void Front(bool front)
	{
		if (!front) return;
		try
		{
			string ini = Path.Combine(Application.persistentDataPath, "mobile.ini");
			if (File.Exists(ini)) Again(File.ReadAllLines(ini));
		}
		catch (Exception e) { Debug.LogWarning("[PortMobile] mobile.ini: " + e.Message); }
	}

	/// <summary>The size to draw for a screen of w x h, or the same size when nothing has to change.</summary>
	public static Vector2Int Size(int w, int h, int want)
	{
		if (want <= 0 || w < h) return new Vector2Int(w, h);
		// never narrower than the game's own 640, so on 4:3 screens the picture gets a few more lines
		if (w * want < 640 * h) want = Mathf.CeilToInt(640f * h / w / 2f) * 2;
		if (h <= want) return new Vector2Int(w, h);
		return new Vector2Int(Mathf.CeilToInt((float)w * want / h / 2f) * 2, want);
	}

	public static void Start()
	{
		if (_started) return;
		_started = true;
		string dir = Application.persistentDataPath;
		try
		{
			string ini = Path.Combine(dir, "mobile.ini");
			if (File.Exists(ini)) Read(File.ReadAllLines(ini));
		}
		catch (Exception e) { Debug.LogWarning("[PortMobile] mobile.ini: " + e.Message); }
		try
		{
			string own = Path.Combine(dir, "controls.ini");
			if (File.Exists(own)) PortControls.Read(File.ReadAllLines(own));
		}
		catch (Exception e) { Debug.LogWarning("[PortMobile] controls.ini: " + e.Message); }
#if PORT_ANDROID && !UNITY_EDITOR
		OpenLog(dir);
		Application.focusChanged += Front;
#endif
	}

	static void OpenLog(string dir)
	{
		try
		{
			string now = Path.Combine(dir, "game.log"), old = Path.Combine(dir, "game.old.log");
			if (File.Exists(now))
			{
				File.Delete(old);
				File.Move(now, old);
				// the last log of each driver stays, also when the player has used the other one since
				string head;
				using (var r = new StreamReader(old)) { var b = new char[600]; head = new string(b, 0, r.Read(b, 0, b.Length)); }
				if (head.Contains("OpenGLES")) File.Copy(old, Path.Combine(dir, "game.gles.log"), true);
				else if (head.Contains("Vulkan")) File.Copy(old, Path.Combine(dir, "game.vulkan.log"), true);
			}
			_log = new StreamWriter(now, false) { AutoFlush = true };
			_log.WriteLine("SIGNALIS port " + Application.version + ", " + DateTime.UtcNow.ToString("yyyy-MM-dd HH:mm") + " UTC");
			_log.WriteLine(SystemInfo.deviceModel + ", " + SystemInfo.operatingSystem);
			_log.WriteLine(SystemInfo.processorType + ", " + SystemInfo.systemMemorySize + " MB");
			_log.WriteLine(SystemInfo.graphicsDeviceName + ", " + SystemInfo.graphicsDeviceType + ", " + SystemInfo.graphicsDeviceVersion);
			_log.WriteLine("screen " + Screen.width + "x" + Screen.height + " " + Screen.currentResolution.refreshRate + " Hz, compute " + SystemInfo.supportsComputeShaders + ", main screen " + (PortScreenFormat.Needed ? "RGBA8" : "RGBA16"));
			_log.WriteLine("mobile " + Now + " limit=" + limit + " lines=" + lines + " potato=" + potato + " wide=" + PortWide.on + " skipintro=" + skipIntro);
			Application.logMessageReceivedThreaded += Log;
			SceneManager.sceneLoaded += (scene, mode) => Write("scene " + scene.name);
			Application.lowMemory += () => Write("LOW MEMORY");
			Write("scene " + SceneManager.GetActiveScene().name);
		}
		catch (Exception e) { _log = null; Debug.LogWarning("[PortMobile] game.log: " + e.Message); }
	}

	static void Log(string message, string stack, LogType type)
	{
		if (type == LogType.Log || type == LogType.Warning) Write(message);
		else Write(type + ": " + message + "\n" + stack);
	}

	static void Write(string s)
	{
		lock (_lock)
		{
			if (_log == null || _written > MaxLog) return;
			if (s == _last) { _repeats++; return; }
			// an error in every frame must not push out everything else
			int seen;
			_seen.TryGetValue(s, out seen);
			if (seen > MaxSame) return;
			if (_seen.Count < 5000) _seen[s] = seen + 1;
			try
			{
				if (_repeats > 0) _log.WriteLine("  (" + _repeats + " more)");
				_last = s; _repeats = 0;
				if (seen == MaxSame) s += "\n  (not written again)";
				if (s.Length > 4000) s = s.Substring(0, 4000);
				_log.WriteLine(DateTime.UtcNow.ToString("HH:mm:ss.f ") + s.TrimEnd());
				_written += s.Length + 12;
				if (_written > MaxLog) _log.WriteLine("(log full)");
			}
			catch (Exception) { _log = null; } // never disturb the game, e.g. when the storage is full
		}
	}

	public static void Update()
	{
		Start();
#if PORT_ANDROID && !UNITY_EDITOR
		if (!_sized && Screen.width > Screen.height)
		{
			_sized = true;
			var s = Size(Screen.width, Screen.height, lines);
			if (s.y != Screen.height) Screen.SetResolution(s.x, s.y, true);
		}
#endif
		Limit();
		if (potato) Potato();
		if (showFps) Count(Time.unscaledDeltaTime);
	}

	static void Limit()
	{
		if (limit > 0)
		{
			// the game's options switch vertical sync back on, and Android ignores the limit then
			if (QualitySettings.vSyncCount != 0) QualitySettings.vSyncCount = 0;
			if (Application.targetFrameRate != limit) Application.targetFrameRate = limit;
		}
#if PORT_ANDROID && !UNITY_EDITOR
		// "VSync off" in the game's options: without a target Android runs at 30, on PC it means as fast as possible
		else if (QualitySettings.vSyncCount == 0 && Application.targetFrameRate < 0) Application.targetFrameRate = Mathf.Max(60, Screen.currentResolution.refreshRate);
#endif
	}

	static void Potato()
	{
		if (PlayerState.settings && !PlayerState.settings.potatoMode) PlayerState.settings.potatoMode = true;
		var f = FogMirrorManager.instance;
		if (!f || f == _done) return;
		_done = f; // once per level. The flags of the game's options stay as they are
		foreach (GameObject g in f.fogs) if (g) g.SetActive(false);
		foreach (GameObject g in f.imposters) if (g) g.SetActive(true);
		foreach (MirrorCameraScript m in f.mirrors) if (m) m.enabled = false;
		foreach (PotatoModeManager p in UnityEngine.Object.FindObjectsOfType<PotatoModeManager>())
			foreach (NonCriticalLight n in p.NCLs) if (n) n.gameObject.SetActive(false);
	}

	public static void Count(float dt)
	{
		_time += dt; _frames++; _worst = Mathf.Max(_worst, dt);
		if (_time < 0.5f) return;
		_text = Mathf.RoundToInt(_frames / _time) + " FPS   " + Mathf.RoundToInt(_worst * 1000f) + " ms";
		_time = _worst = 0f; _frames = 0;
	}

	public static string Text { get { return _text; } }

	public static void Draw()
	{
		if (!showFps || _text.Length == 0) return;
		if (_style == null) { _style = new GUIStyle { alignment = TextAnchor.UpperCenter, fontStyle = FontStyle.Bold }; }
		_style.fontSize = Mathf.Max(9, Mathf.RoundToInt(Screen.height * 0.03f));
		var r = new Rect(0, Screen.height * 0.008f, Screen.width, Screen.height * 0.05f);
		_style.normal.textColor = Color.black;
		GUI.Label(new Rect(r.x + 1, r.y + 1, r.width, r.height), _text, _style);
		_style.normal.textColor = new Color(0.6f, 1f, 0.6f);
		GUI.Label(r, _text, _style);
	}
}
