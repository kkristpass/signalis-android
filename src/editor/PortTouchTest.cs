// SIGNALIS Android port - drives PortTouch with simulated fingers and pad events (no phone needed).
// Unity.exe -batchmode -quit -nographics -projectPath <proj> -executeMethod PortTouchTest.Run
using System.Collections.Generic;
using System.IO;
using System.Text;
using UnityEditor;
using UnityEngine;
using M = PortTouch.Mode;

public static class PortTouchTest
{
    static readonly Vector2 S = new Vector2(2424, 1080);
    static readonly Rect Safe = new Rect(80, 0, 2264, 1080);
    static readonly Dictionary<int, Vector2> down = new Dictionary<int, Vector2>();
    static float time;
    static bool pad, radio = true, tuner, armed = true;
    static int inv = 1, fails, checks;
    static bool lockV;

    static void Step(M m, int began = -1, bool padActive = false, bool key = false)
    {
        time += 0.02f;
        var l = new List<PortTouch.Finger>();
        foreach (var k in down) l.Add(new PortTouch.Finger(k.Key, k.Value, k.Key == began));
        PortTouch.Step(l, S, Safe, m, armed, radio, tuner, inv, pad, padActive, key, time, lockV);
    }
    static void Down(M m, int id, Vector2 p) { down[id] = p; Step(m, id); }
    static void Up(M m, int id) { down.Remove(id); Step(m); }
    static Vector2 B(string n) { foreach (var b in PortTouch.Buttons) if (b.label == n) return b.center; Check(false, "button " + n + " exists"); return Vector2.zero; }
    static bool Has(string n) { foreach (var b in PortTouch.Buttons) if (b.label == n) return true; return false; }
    static bool H(int a) { return PortTouch.Held(a); }
    static void Check(bool ok, string what) { checks++; if (!ok) fails++; Debug.Log("[TouchTest] " + (ok ? "ok   " : "FAIL ") + what); }
    static void Reset() { down.Clear(); PortTouch.ResetAll(); PortTouch.AimHoldsButton = true; pad = tuner = lockV = false; armed = radio = true; inv = 1; time += 100; }

    public static void Run()
    {
        // the mod "Camera": the right side turns the view
        Reset(); Step(M.Play); PortTouch.LookMode = true; Down(M.Play, 1, new Vector2(1500, 500)); Check(PortTouch.Look == Vector2.zero, "look: nothing on touch-down");
        down[1] += new Vector2(108, -54); Step(M.Play); Check((PortTouch.Look - new Vector2(0.1f, -0.05f)).magnitude < 1e-4f && PortTouch.Peek == Vector2.zero, "look: as far as the finger moved, no stick"); Step(M.Play); Check(PortTouch.Look == Vector2.zero, "look: finger still, view still");
        { Vector2 o, q; Check(!PortTouch.Stick(1, out o, out q), "look: no stick ring"); } Down(M.Play, 2, new Vector2(400, 400)); down[2] += new Vector2(0, 130); down[1] += new Vector2(54, 0); Step(M.Play); Check(PortTouch.Move.y > 0.9f && Mathf.Abs(PortTouch.Look.x - 0.05f) < 1e-4f, "look: walk and turn together"); Up(M.Play, 1); Up(M.Play, 2); Check(PortTouch.Look == Vector2.zero, "look: released");
        foreach (var n in new[] { "FIRE", "AIM", "USE" }) { Down(M.Play, 1, B(n)); down[1] += new Vector2(108, 0); Step(M.Play); Check(Mathf.Abs(PortTouch.Look.x - 0.1f) < 1e-4f && PortTouch.Peek == Vector2.zero, "look: drag from " + n); Up(M.Play, 1); }
        Down(M.Play, 1, B("RELOAD")); down[1] += new Vector2(108, 0); Step(M.Play); Check(PortTouch.Look == Vector2.zero, "look: not from RELOAD"); Up(M.Play, 1);
        Down(M.Walk, 1, new Vector2(1500, 500)); down[1] += new Vector2(108, 0); Step(M.Walk); Check(PortTouch.Look == Vector2.zero && PortTouch.Peek.x > 0.5f, "look: the game's own first person keeps its stick"); Up(M.Walk, 1); PortTouch.LookMode = false;
        // every button gives its action, and only that
        foreach (M m in System.Enum.GetValues(typeof(M)))
            for (inv = 0; inv < 3; inv++)
            {
                int save = inv; Reset(); inv = save; tuner = true; Step(m);
                if (PortTouch.Brief) { Down(m, 9, new Vector2(1212, 500)); Up(m, 9); }
                var copy = new List<PortTouch.Button>(PortTouch.Buttons);
                foreach (var b in copy)
                {
                    Down(m, 1, b.center);
                    int got = 0; for (int a = 0; a < 32; a++) if (H(a)) got |= 1 << a;
                    bool ok = got == b.actions && PortTouch.Tune == b.tune && PortTouch.Move == new Vector2(0, b.vertical) && PortTouch.UiMove == PortTouch.Move && !PortTouch.Click;
                    if (!ok) Check(false, m + " " + b.label + " gives " + got + " wanted " + b.actions);
                    checks++;
                    Up(m, 1);
                    if (b.label == "AIM") { Check(H(5), "AIM stays on"); Down(m, 1, b.center); Up(m, 1); Check(!H(5), "AIM second tap off"); }
                    got = 0; for (int a = 0; a < 32; a++) if (H(a)) got |= 1 << a;
                    if (got != 0) Check(false, m + " " + b.label + " still held after release");
                    float r = b.radius;
                    if (b.center.x - r < Safe.xMin || b.center.x + r > Safe.xMax || b.center.y - r < 0 || b.center.y + r > S.y) Check(false, m + " " + b.label + " off screen");
                    foreach (var c in copy) if (c.label != b.label && Vector2.Distance(b.center, c.center) < r + c.radius) Check(false, m + " " + b.label + " overlaps " + c.label);
                }
            }

        // gamepad: connect hides, touch shows, pad use hides, disconnect shows
        Reset(); Step(M.Play); Check(PortTouch.Visible, "touch controls shown at start");
        pad = true; Step(M.Play); Check(!PortTouch.Visible, "connecting a pad hides them");
        for (int i = 0; i < 50; i++) Step(M.Play); Check(!PortTouch.Visible, "they stay hidden");
        Down(M.Play, 1, B("FIRE")); Check(PortTouch.Visible, "touching the screen shows them"); Check(!H(9), "that first touch does not fire");
        Step(M.Play, -1, true); Check(PortTouch.Visible, "a held finger wins over the pad");
        Up(M.Play, 1); Down(M.Play, 1, B("FIRE")); Check(H(9), "the next touch fires"); Up(M.Play, 1);
        Check(PortTouch.Visible, "shown while the pad is idle");
        Step(M.Play, -1, true); Check(!PortTouch.Visible, "using the pad hides them again");
        pad = false; Step(M.Play); Check(PortTouch.Visible, "disconnecting the pad shows them");
        pad = true; Step(M.Play); Check(!PortTouch.Visible, "reconnecting hides them");
        Down(M.Play, 1, new Vector2(400, 400)); down[1] = new Vector2(500, 400); Step(M.Play); Check(PortTouch.Move.x > 0.7f, "the waking touch can already move"); Up(M.Play, 1);
        Reset(); pad = true; Step(M.Play); Check(!PortTouch.Visible, "pad connected at launch: hidden");
        Reset(); Step(M.Play, -1, false, true); Check(!PortTouch.Visible, "keyboard hides them");

        // combat with two thumbs
        Reset(); Step(M.Play);
        Down(M.Play, 1, new Vector2(400, 400)); down[1] = new Vector2(400, 500); Step(M.Play);
        Check(PortTouch.Move.y > 0.7f && PortTouch.Move.x == 0f && !PortTouch.Run, "stick up walks");
        down[1] = new Vector2(400, 545); Step(M.Play); Check(PortTouch.Run, "past the ring runs");
        down[1] = new Vector2(400, 500); Step(M.Play);
        Down(M.Play, 2, B("AIM")); Check(H(5), "AIM"); Step(M.Aiming); Up(M.Aiming, 2);
        Check(H(5) && PortTouch.Move.y > 0.5f, "aiming goes on while strafing");
        Down(M.Aiming, 2, new Vector2(1600, 600)); down[2] = new Vector2(1500, 600); Step(M.Aiming);
        Check(PortTouch.Peek.x < -0.7f && !H(2) && !H(4), "right drag aims left, no Use or Cancel"); Up(M.Aiming, 2);
        Check(H(5) && PortTouch.Peek == Vector2.zero, "aim direction released, still aiming");
        var fire = B("FIRE"); Down(M.Aiming, 2, fire); Check(H(9) && H(5), "FIRE while aiming");
        down[2] = fire + new Vector2(0, 100); Step(M.Aiming); Check(PortTouch.Peek.y > 0.7f && H(9), "dragging from FIRE steers"); Up(M.Aiming, 2);
        Down(M.Aiming, 2, B("AIM")); Check(!H(5), "AIM off"); Up(M.Aiming, 2);
        Down(M.Play, 2, B("AIM")); Up(M.Play, 2); Step(M.Inventory); Step(M.Play); Check(!H(5), "opening the bag ends aiming");
        Check(PortTouch.Move.y > 0.5f, "move finger survives screen changes");
        armed = false; Down(M.Play, 2, B("AIM")); Up(M.Play, 2); Check(!H(5), "no weapon: AIM does not stay on"); armed = true;
        PortTouch.AimHoldsButton = false; Down(M.Play, 2, B("AIM")); Check(H(5), "toggle setting: press"); Up(M.Play, 2); Check(!H(5), "toggle setting: released");

        // a press must not leak into the next screen
        Reset(); Step(M.Play); Down(M.Play, 1, B("USE")); Check(H(2), "USE"); Step(M.Dialogue); Check(!H(2) && !H(3), "USE held into a dialogue does not skip it"); Up(M.Dialogue, 1);
        Down(M.Dialogue, 1, new Vector2(1600, 500)); Check(H(2) && H(3), "tap right goes on"); Up(M.Dialogue, 1); Check(!H(2), "released");
        Down(M.Dialogue, 1, new Vector2(600, 500)); Up(M.Dialogue, 1); Check(H(2), "short tap left goes on"); Step(M.Dialogue); Check(!H(2), "for one frame");
        Down(M.Event, 1, new Vector2(600, 500)); down[1] = new Vector2(700, 500); Step(M.Event); Up(M.Event, 1); Check(!H(2), "a drag on the left is not a tap");
        Reset(); Step(M.Inventory); Down(M.Inventory, 1, new Vector2(1300, 600)); Check(!H(3), "bag: background tap does nothing"); Up(M.Inventory, 1);
        Reset(); Step(M.Cutscene); var skip = B("SKIP"); Down(M.Cutscene, 1, skip); Check(!H(4), "hidden SKIP only appears"); Up(M.Cutscene, 1); Down(M.Cutscene, 1, skip); Check(H(4), "then SKIP works"); Up(M.Cutscene, 1);
        Reset(); Step(M.Event); Down(M.Event, 1, new Vector2(1500, 500)); Down(M.Event, 2, new Vector2(1700, 500)); Check(H(4) && !H(2), "two fingers cancel"); Up(M.Event, 2); Step(M.Event); Check(!H(2) && !H(4), "the finger left does not press"); Up(M.Event, 1); Check(!H(2), "and lifting it does not either");

        // cursor menus: drag moves, tap presses once, after the cursor had time to rest
        Reset(); Step(M.Pointer); PortTouch.PointerOver = true;
        Down(M.Pointer, 1, new Vector2(1500, 500)); Check(!PortTouch.Click && !H(3), "touching a menu entry does not press yet");
        for (int i = 0; i < 5; i++) Step(M.Pointer); Check(!PortTouch.Click && !H(2) && !H(3), "nor while the finger rests");
        Up(M.Pointer, 1); Check(PortTouch.Click, "lifting it presses"); Step(M.Pointer); Check(!PortTouch.Click, "once");
        Down(M.Pointer, 1, new Vector2(1500, 500)); down[1] = new Vector2(1500, 700); Step(M.Pointer); Check(PortTouch.Move == Vector2.zero && PortTouch.UiMove == Vector2.zero, "dragging does not step the menu"); Up(M.Pointer, 1);
        int clicks = 0; for (int i = 0; i < 6; i++) { if (PortTouch.Click) clicks++; Step(M.Pointer); } Check(clicks == 0, "a drag moves the cursor without pressing");
        Down(M.Pointer, 1, new Vector2(300, 500)); down[1] = new Vector2(300, 700); Step(M.Pointer); Check(PortTouch.Move == Vector2.zero, "same on the left side"); Up(M.Pointer, 1); Step(M.Pointer);
        Down(M.Pointer, 1, new Vector2(300, 500)); Up(M.Pointer, 1); clicks = PortTouch.Click ? 1 : 0; Check(clicks == 0, "a very short tap waits for the cursor");
        for (int i = 0; i < 6; i++) { Step(M.Pointer); if (PortTouch.Click) clicks++; } Check(clicks == 1, "then presses once");
        Down(M.Pointer, 1, new Vector2(1500, 500)); clicks = 0; for (int i = 0; i < 40; i++) { Step(M.Pointer); if (PortTouch.Click) clicks++; }
        Check(clicks == 1 && H(3), "a long press presses once and holds Confirm"); Up(M.Pointer, 1); Check(!PortTouch.Click && !H(3), "and ends when lifted");
        PortTouch.PointerOver = false; Down(M.Pointer, 1, new Vector2(1500, 500)); clicks = 0; for (int i = 0; i < 40; i++) { Step(M.Pointer); if (PortTouch.Click) clicks++; }
        Check(clicks == 0 && !H(3), "a long press on nothing does nothing"); Up(M.Pointer, 1);
        Reset(); Step(M.Dialogue); Down(M.Dialogue, 1, new Vector2(1500, 500)); Step(M.Pointer); Up(M.Pointer, 1); clicks = 0; for (int i = 0; i < 6; i++) { if (PortTouch.Click) clicks++; Step(M.Pointer); }
        Check(clicks == 0, "a finger from the screen before does not press");

        // event screens
        Reset(); Step(M.Event); Down(M.Event, 1, new Vector2(1500, 500)); Check(!H(2), "puzzle: touching does not press yet"); Up(M.Event, 1); Check(H(2), "lifting presses"); Step(M.Event); Check(!H(2), "for one frame");
        Down(M.Event, 1, new Vector2(1500, 500)); down[1] = new Vector2(1700, 500); Step(M.Event); Up(M.Event, 1); Check(!H(2), "puzzle: a drag does not press");
        Down(M.Event, 1, new Vector2(1500, 500)); for (int i = 0; i < 20; i++) Step(M.Event); Check(H(2), "puzzle: kept still holds Use"); Up(M.Event, 1); Check(!H(2), "until lifted");

        // map and bag
        Reset(); inv = 0; lockV = true; Step(M.Inventory);
        foreach (float x in new[] { 500f, 1500f })
        {
            Down(M.Inventory, 1, new Vector2(x, 500)); down[1] = new Vector2(x, 620); Step(M.Inventory);
            Check(PortTouch.Move.y > 0.7f && PortTouch.UiMove == Vector2.zero && PortTouch.MapDrag, "map drag at " + x + " scrolls and does not change the screen"); Up(M.Inventory, 1);
        }
        Down(M.Inventory, 1, B("ITEMS")); Check(PortTouch.UiMove.y == 1 && PortTouch.ScreenButton && !PortTouch.MapDrag, "ITEMS button leaves the map");
        inv = 1; lockV = false; Step(M.Inventory); Check(PortTouch.UiMove == Vector2.zero, "and does not go on to the next screen"); Up(M.Inventory, 1);
        Down(M.Inventory, 1, new Vector2(500, 500)); down[1] = new Vector2(600, 580); Step(M.Inventory); Check(PortTouch.UiMove.x > 0.6f && PortTouch.UiMove.y == 0, "bag: a slanted drag only picks items"); Up(M.Inventory, 1);

        var sb = new StringBuilder();
        foreach (M m in new[] { M.Play, M.Aiming, M.Inventory, M.Event, M.Walk })
        {
            Reset(); if (m == M.Inventory) inv = 2; Step(m);
            foreach (var b in PortTouch.Buttons) sb.AppendLine(string.Join(";", m, b.label, b.center.x.ToString("F0"), b.center.y.ToString("F0"), b.radius.ToString("F0")));
        }
        File.WriteAllText("C:/signalis/logs/touch-layout.txt", sb.ToString());
        Debug.Log("[TouchTest] RESULT checks=" + checks + " fails=" + fails);
        EditorApplication.Exit(fails == 0 ? 0 : 1);
    }
}
