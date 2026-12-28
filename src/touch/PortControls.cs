// SIGNALIS Android port - the player's own controls, chosen on the start page of the app (Mobile settings).
// The launcher writes controls.ini into the app's files folder, and the game reads it once at the start:
//   pad.<action>=<button>             gamepad: action id of the game, button of the Gamepad template in PortGamepadData
//   touch.<LABEL>=<L|R>,x,y,r,<0|1>,s touch button in gameplay: distance from the left or right edge, height, radius (all
//                                     in heights of the screen), 1 = hidden, and its own strength in percent (0 = as all)
//   alpha=<10..100>                   how strongly the touch buttons are drawn, in percent
// Lines that make no sense are left out, so a damaged file gives the normal controls.
using System.Collections.Generic;
using System.Globalization;
using UnityEngine;

public static class PortControls
{
	public struct Place { public bool right, hidden; public float x, y, r, alpha; }

	/// <summary>Gameplay actions that can get another gamepad button. Menus always keep their buttons.</summary>
	public static readonly int[] PadActions = { 2, 5, 6, 7, 8, 9, 10, 14, 21, 29 };
	/// <summary>Buttons of the template: A B X Y, L1 L2 R1 R2, Back Start, L3 R3, cross. No sticks and no guide button.</summary>
	public static readonly int[] PadButtons = { 4, 5, 7, 8, 10, 11, 12, 13, 14, 15, 17, 18, 19, 20, 21, 22 };

	public static float Alpha = 1f;
	private static readonly Dictionary<int, int> pad = new Dictionary<int, int>();
	private static readonly Dictionary<string, Place> touch = new Dictionary<string, Place>();
	private static readonly PortGamepadData.Binding[][] layouts = new PortGamepadData.Binding[PortGamepadData.Layouts.Length][];

	public static void Read(string[] rows)
	{
		pad.Clear(); touch.Clear(); Alpha = 1f;
		System.Array.Clear(layouts, 0, layouts.Length);
		foreach (string row in rows)
		{
			int at = row.IndexOf('=');
			if (at < 1) continue;
			string key = row.Substring(0, at).Trim(), value = row.Substring(at + 1).Trim();
			int a, b;
			if (key == "alpha")
			{
				if (int.TryParse(value, out a) && a >= 10 && a <= 100) Alpha = a / 100f;
			}
			else if (key.StartsWith("pad."))
			{
				if (int.TryParse(key.Substring(4), out a) && int.TryParse(value, out b) && System.Array.IndexOf(PadActions, a) >= 0 && System.Array.IndexOf(PadButtons, b) >= 0) pad[a] = b;
			}
			else if (key.StartsWith("touch."))
			{
				string[] v = value.Split(',');
				var p = new Place();
				if (v.Length < 5 || v.Length > 6 || (v[0] != "L" && v[0] != "R") || !Number(v[1], out p.x) || !Number(v[2], out p.y) || !Number(v[3], out p.r)) continue;
				p.right = v[0] == "R"; p.hidden = v[4] == "1";
				p.x = Mathf.Clamp(p.x, 0f, 3f); p.y = Mathf.Clamp(p.y, 0.02f, 0.98f); p.r = Mathf.Clamp(p.r, 0.03f, 0.2f);
				if (v.Length == 6 && int.TryParse(v[5], out a) && a >= 10 && a <= 100) p.alpha = a / 100f;
				touch[key.Substring(6)] = p;
			}
		}
	}

	private static bool Number(string s, out float f)
	{
		return float.TryParse(s, NumberStyles.Float, CultureInfo.InvariantCulture, out f) && !float.IsNaN(f) && !float.IsInfinity(f);
	}

	public static bool Touch(string label, out Place p) { return touch.TryGetValue(label, out p); }

	/// <summary>The bindings of one of the game's three layouts, with the player's buttons in place of the game's.</summary>
	public static PortGamepadData.Binding[] Bindings(int layout)
	{
		layout = Mathf.Clamp(layout, 0, PortGamepadData.Layouts.Length - 1);
		if (pad.Count == 0) return PortGamepadData.Layouts[layout];
		if (layouts[layout] != null) return layouts[layout];
		var list = new List<PortGamepadData.Binding>();
		var done = new HashSet<int>();
		foreach (PortGamepadData.Binding b in PortGamepadData.Layouts[layout])
		{
			int own;
			if (!pad.TryGetValue(b.action, out own)) { list.Add(b); continue; }
			// the first binding of the action gets the new button, the others of the same action go away
			if (done.Add(b.action)) list.Add(new PortGamepadData.Binding(b.action, own, 1, 0, false));
		}
		return layouts[layout] = list.ToArray();
	}
}
