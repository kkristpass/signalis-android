// SIGNALIS Android port - on-screen helpers drawn with IMGUI on top of everything:
//  - the touch controls of PortTouch: buttons, move and aim stick rings (only while touch is in use),
//  - the frame rate display of PortMobile,
//  - a full-screen black fade used by door traversal (PortHud.FadeTo).
// Created by PortRewiredPlayer (the Rewired stand-in) on its first poll and kept across scenes. In
// cutscenes and menus the single button shows for a few seconds after a touch.
using UnityEngine;

public class PortHud : MonoBehaviour
{
	static PortHud _inst;
	static Texture2D _ring, _dot, _disc, _black;
	static GUIStyle _label;
	static bool _show;
	static float _fade, _fadeTarget, _fadeSpeed = 4f;

	public static float FadeAmount { get { return _fade; } }

	public static void Ensure()
	{
		if (_inst) return;
		var go = new GameObject("PortHud");
		DontDestroyOnLoad(go);
		_inst = go.AddComponent<PortHud>();
		PortMobile.Start();
		if (PortShaderCheck.on)
		{
			UnityEngine.SceneManagement.SceneManager.sceneLoaded += (scene, mode) => _inst.StartCoroutine(PortShaderCheck.Run());
			_inst.StartCoroutine(PortShaderCheck.Run());
		}
	}

	/// <summary>Fades the screen to black (1) or clear (0) over 1/speed seconds (unscaled time).</summary>
	public static void FadeTo(float target, float speed = 4f)
	{
		Ensure();
		_fadeTarget = Mathf.Clamp01(target);
		_fadeSpeed = Mathf.Max(0.01f, speed);
	}

	public static void SetFade(float value) { Ensure(); _fade = _fadeTarget = Mathf.Clamp01(value); }

	static Texture2D Circle(int size, float inner, float alpha)
	{
		var t = new Texture2D(size, size, TextureFormat.RGBA32, false);
		float r = size * 0.5f;
		for (int y = 0; y < size; y++)
			for (int x = 0; x < size; x++)
			{
				float d = Vector2.Distance(new Vector2(x + 0.5f, y + 0.5f), new Vector2(r, r)) / r;
				float a = alpha * Mathf.Clamp01((1f - d) * r) * Mathf.Clamp01((d - inner) * r + 1f); // soft edges
				t.SetPixel(x, y, new Color(1f, 1f, 1f, a));
			}
		t.Apply();
		return t;
	}

	void Update()
	{
		PortMobile.Update();
		PortEnemyCam.Update();
		PortTouch.Poll(); // also while the game has input suspended, so no finger is missed
		_show = PortTouch.Visible && !PlayerState.suspendInput && !PlayerState.suspendInputCheats
			&& !(PortTouch.mode == PortTouch.Mode.Cutscene && InventoryBase.inventoryQueued)
			&& (!PortTouch.Brief || PortTouch.BriefShown(Time.unscaledTime));
		_fade = Mathf.MoveTowards(_fade, _fadeTarget, Time.unscaledDeltaTime * _fadeSpeed);
	}

	static void DrawStick(int which)
	{
		Vector2 o, p;
		if (!PortTouch.Stick(which, out o, out p)) return;
		float r = PortTouch.StickRadius;
		// GUI space has y down.
		GUI.DrawTexture(new Rect(o.x - r, Screen.height - o.y - r, 2 * r, 2 * r), _ring);
		var d = Vector2.ClampMagnitude(p - o, r);
		float k = r * 0.45f;
		GUI.DrawTexture(new Rect(o.x + d.x - k, Screen.height - (o.y + d.y) - k, 2 * k, 2 * k), _dot);
	}

	static void DrawControls()
	{
		if (!_ring) { _ring = Circle(256, 0.93f, 0.45f); _dot = Circle(128, 0f, 0.45f); _disc = Circle(256, 0f, 1f); }
		if (_label == null)
		{
			_label = new GUIStyle { alignment = TextAnchor.MiddleCenter, fontStyle = FontStyle.Bold };
			_label.normal.textColor = Color.white;
		}
		var old = GUI.color;
		GUI.color = new Color(1f, 1f, 1f, PortControls.Alpha);
		if (!PortTouch.Brief) DrawStick(0);
		DrawStick(1);
		for (int i = 0; i < PortTouch.Buttons.Count; i++)
		{
			var b = PortTouch.Buttons[i];
			bool on = PortTouch.ButtonHeld(i) || (b.actions == 1 << PortTouch.ActionAim && (PortTouch.AimLatched || PlayerState.aiming));
			var rect = new Rect(b.center.x - b.radius, Screen.height - b.center.y - b.radius, 2 * b.radius, 2 * b.radius);
			GUI.color = on ? new Color(0.75f, 0.1f, 0.1f, 0.6f * b.alpha) : new Color(0f, 0f, 0f, 0.35f * b.alpha);
			GUI.DrawTexture(rect, _disc);
			GUI.color = new Color(1f, 1f, 1f, (on ? 1f : 0.8f) * b.alpha);
			GUI.DrawTexture(rect, _ring);
			_label.fontSize = Mathf.Max(8, Mathf.RoundToInt(b.radius * (b.label.Length > 5 ? 0.36f : 0.42f)));
			GUI.Label(rect, b.label, _label);
		}
		GUI.color = old;
	}

	void OnGUI()
	{
		if (Event.current.type != EventType.Repaint) return;
		GUI.depth = -1000;
		PortMobile.Draw();
		if (_show) DrawControls();
		if (_fade > 0.001f)
		{
			if (!_black) { _black = new Texture2D(1, 1); _black.SetPixel(0, 0, Color.white); _black.Apply(); }
			var c = GUI.color; GUI.color = new Color(0, 0, 0, _fade);
			GUI.DrawTexture(new Rect(0, 0, Screen.width, Screen.height), _black);
			GUI.color = c;
		}
	}
}
