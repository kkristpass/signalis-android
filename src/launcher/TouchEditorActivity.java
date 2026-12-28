package local.signalisport.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;

/** Move, resize and hide the touch buttons of the game, on the whole screen as in the game. */
public final class TouchEditorActivity extends Activity {
    private ControlSettings set;
    private Board board;
    private TextView info;
    private Button hide;
    private String chosen;
    private boolean changed;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        File d = getExternalFilesDir(null);
        if (d == null) { finish(); return; }
        set = new ControlSettings(d);
        FrameLayout all = new FrameLayout(this);
        board = new Board(this);
        all.addView(board, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setGravity(Gravity.CENTER_HORIZONTAL);
        info = new TextView(this);
        info.setTextColor(Color.WHITE); info.setTextSize(14); info.setGravity(Gravity.CENTER); info.setPadding(0, 0, 0, dp(6));
        tools.addView(info);
        LinearLayout one = new LinearLayout(this), two = new LinearLayout(this);
        add(one, "Smaller", new Runnable() { @Override public void run() { size(1 / 1.1f); } });
        add(one, "Bigger", new Runnable() { @Override public void run() { size(1.1f); } });
        hide = add(one, "Hide", new Runnable() { @Override public void run() { hide(); } });
        add(two, "Fainter", new Runnable() { @Override public void run() { alpha(-10); } });
        add(two, "Stronger", new Runnable() { @Override public void run() { alpha(10); } });
        add(two, "Reset all", new Runnable() { @Override public void run() { reset(); } });
        add(two, "Done", new Runnable() { @Override public void run() { if (store()) finish(); } });
        tools.addView(one); tools.addView(two);
        all.addView(tools, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(all);
        tell();
    }

    @Override public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        // the same area as the game: without the bars of Android
        if (on) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override protected void onPause() { store(); super.onPause(); }

    private boolean store() {
        if (!changed || set == null) return true;
        try { set.save(); changed = false; return true; }
        catch (IOException e) { Log.e(LauncherActivity.TAG, "controls", e); if (!isFinishing()) new AlertDialog.Builder(this).setMessage("The buttons could not be saved. Check that your phone has free space.").setPositiveButton("OK", null).show(); return false; }
    }

    private void tell() {
        ControlSettings.Place p = chosen == null ? null : set.place(chosen);
        info.setText(p == null ? "Drag a button to move it. Tap one to change only that one.\nNo button chosen: Fainter and Stronger change all.   All: " + set.alpha + "%" : chosen + (p.hidden ? " is hidden in the game" : "") + "   Strength " + set.strength(p) + "%");
        hide.setText(p != null && p.hidden ? "Show" : "Hide");
        board.invalidate();
    }

    private void size(float f) {
        if (chosen == null) return;
        ControlSettings.Place p = set.place(chosen);
        p.r = Math.max(.035f, Math.min(.19f, p.r * f));
        board.keepInside(p); set.put(chosen, p); changed = true; tell();
    }

    private void hide() {
        if (chosen == null) return;
        // without PAUSE there is no way to the menu by touch
        if (chosen.equals("PAUSE")) { info.setText("PAUSE cannot be hidden: you need it to reach the menu."); return; }
        ControlSettings.Place p = set.place(chosen);
        p.hidden = !p.hidden; set.put(chosen, p); changed = true; tell();
    }

    /** The chosen button alone, or all when none is chosen. */
    private void alpha(int by) {
        if (chosen != null) { ControlSettings.Place p = set.place(chosen); p.alpha = Math.max(20, Math.min(100, set.strength(p) + by)); set.put(chosen, p); }
        else { set.alpha = Math.max(20, Math.min(100, set.alpha + by)); for (String l : ControlSettings.LABELS) { ControlSettings.Place p = set.place(l); p.alpha = 0; set.put(l, p); } }
        changed = true; tell();
    }

    private void reset() {
        new AlertDialog.Builder(this).setMessage("Put all touch buttons back to normal?").setPositiveButton("Reset", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) { set.touch.clear(); set.alpha = 100; chosen = null; changed = true; tell(); } }).setNegativeButton("Cancel", null).show();
    }

    private Button add(LinearLayout row, String s, final Runnable r) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(Color.WHITE); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(s.equals("Done") ? 0xFFB3261E : 0xFF2A2E33));
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        row.addView(b, new LinearLayout.LayoutParams(dp(92), dp(48)));
        return b;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    /** Draws the buttons like PortHud does in the game. */
    private final class Board extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int left, right;
        private String held;
        private float dx, dy;

        Board(Context c) { super(c); }

        @Override public WindowInsets onApplyWindowInsets(WindowInsets i) {
            // Unity's safe area: the screen without the camera hole
            android.view.DisplayCutout c = i.getDisplayCutout();
            left = c == null ? 0 : c.getSafeInsetLeft(); right = c == null ? 0 : c.getSafeInsetRight();
            invalidate();
            return super.onApplyWindowInsets(i);
        }

        private float h() { return Math.max(1, getHeight()); }
        private float cx(ControlSettings.Place p) { return p.right ? getWidth() - right - p.x * h() : left + p.x * h(); }
        private float cy(ControlSettings.Place p) { return h() - p.y * h(); }

        private void move(ControlSettings.Place p, float x, float y) {
            float r = p.r * h();
            x = Math.max(left + r, Math.min(getWidth() - right - r, x)); y = Math.max(r, Math.min(h() - r, y));
            p.right = x > (left + getWidth() - right) / 2f; // from the nearer edge, so it fits other screens too
            p.x = (p.right ? getWidth() - right - x : x - left) / h(); p.y = 1 - y / h();
        }
        void keepInside(ControlSettings.Place p) { move(p, cx(p), cy(p)); }

        @Override protected void onDraw(Canvas g) {
            g.drawColor(0xFF101114);
            float w = h() * 16 / 9;
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF1C1F24); g.drawRect((getWidth() - w) / 2, 0, (getWidth() + w) / 2, h(), paint);
            paint.setTextAlign(Paint.Align.CENTER); paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setColor(0xFF5A5F66); paint.setTextSize(h() * .035f); g.drawText("Drag anywhere here to walk", getWidth() * .25f, h() * .55f, paint);
            for (String l : ControlSettings.LABELS) {
                ControlSettings.Place p = set.place(l);
                float x = cx(p), y = cy(p), r = p.r * h(), a = p.hidden ? .25f : set.strength(p) / 100f;
                paint.setStyle(Paint.Style.FILL); paint.setColor(l.equals(chosen) ? 0xBF1A1A : 0); paint.setAlpha(Math.round((l.equals(chosen) ? 153 : 90) * a)); g.drawCircle(x, y, r, paint);
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(r * .07f); paint.setColor(Color.WHITE); paint.setAlpha(Math.round(110 * a)); g.drawCircle(x, y, r * .96f, paint);
                paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE); paint.setAlpha(Math.round(204 * a)); paint.setTextSize(r * (l.length() > 5 ? .36f : .42f)); g.drawText(l, x, y + paint.getTextSize() * .35f, paint);
                if (p.hidden) { paint.setStrokeWidth(r * .08f); paint.setAlpha(150); g.drawLine(x - r * .7f, y + r * .7f, x + r * .7f, y - r * .7f, paint); }
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    held = null; float best = 1.2f;
                    for (String l : ControlSettings.LABELS) { ControlSettings.Place p = set.place(l); float d = (float) Math.hypot(e.getX() - cx(p), e.getY() - cy(p)) / (p.r * h()); if (d < best) { best = d; held = l; dx = cx(p) - e.getX(); dy = cy(p) - e.getY(); } }
                    chosen = held; tell();
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    if (held != null) { ControlSettings.Place p = set.place(held); move(p, e.getX() + dx, e.getY() + dy); set.put(held, p); changed = true; invalidate(); }
                    return true;
                default: held = null; return true;
            }
        }
    }
}
