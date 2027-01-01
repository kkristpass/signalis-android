package local.signalisport.launcher;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.Switch;
import android.widget.CompoundButton;
import android.widget.TextView;

/** The look of the launcher: one column with cards. Every setting has a "?" that opens its explanation. */
abstract class PageActivity extends Activity {
    static final int WHITE = 0xFFF2F2F2, GREY = 0xFFB4B8BD, DIM = 0xFF878C93, RED = 0xFFC62E26, CARD = 0xFF191C20, PART = 0xFF262A30, LINE = 0xFF2E333A, WARN = 0xFFFFB4AB, GOLD = 0xFFFFD79B;

    LinearLayout page;
    ScrollView scroll;
    /** Where the next part goes: the page, or the card that is open. */
    private LinearLayout into;

    interface Pick { void at(int i); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        page = column();
        into = page;
        LinearLayout middle = new LinearLayout(this);
        middle.setGravity(Gravity.CENTER_HORIZONTAL);
        middle.addView(page, new LinearLayout.LayoutParams(Math.min(dp(600), getResources().getDisplayMetrics().widthPixels), -2));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(middle);
        setContentView(scroll);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        page.getLayoutParams().width = Math.min(dp(600), getResources().getDisplayMetrics().widthPixels);
        page.requestLayout();
    }

    void clear() {
        page.removeAllViews();
        into = page;
        page.setPadding(dp(20), dp(28), dp(20), dp(40));
    }

    /** A page behind the first one: arrow, name, and what it is for behind the "?". */
    void title(String name, String help, final Runnable back) {
        clear();
        LinearLayout r = line();
        ImageView a = icon("i_back", WHITE, 24);
        a.setPadding(dp(12), dp(12), dp(12), dp(12));
        a.setBackground(pressable(PART, dp(24), 0));
        a.setContentDescription("Back");
        click(a, back);
        r.addView(a, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView t = letters(name, 24, WHITE);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
        l.leftMargin = dp(16);
        r.addView(t, l);
        TextView more = help == null ? null : letters(help, 14, GREY);
        if (more != null) r.addView(ask(name, more));
        page.addView(r);
        if (more != null) add(more, 10);
    }

    /** What follows is drawn in a card, until close(). */
    void card() {
        into = column();
        into.setPadding(dp(16), dp(4), dp(16), dp(14));
        into.setBackground(shape(CARD, dp(16), LINE));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(12);
        page.addView(into, l);
    }

    void close() { into = page; }

    void section(String s) {
        close();
        TextView t = letters(s.toUpperCase(java.util.Locale.ROOT), 12, DIM);
        t.setLetterSpacing(.14f);
        add(t, 26);
    }

    /** A card with a coloured edge for something the player should know. */
    void notice(String s, int color) {
        TextView t = letters(s, 15, color);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        t.setBackground(shape(CARD, dp(16), color & 0xFFFFFF | 0x88000000));
        close();
        add(t, 14);
    }

    TextView text(String s, int size, int color) { TextView t = letters(s, size, color); add(t, 12); return t; }

    /** Name and "?", explanation below when it is opened. */
    void heading(String name, String help) {
        LinearLayout r = line();
        TextView t = letters(name, 17, WHITE), more = letters(help, 14, GREY);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(ask(name, more));
        add(r, 6);
        add(more, 2);
    }

    void button(String s, boolean main, Runnable r) {
        TextView b = letters(s, main ? 17 : 16, Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(main ? 56 : 50));
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        if (main) b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        b.setBackground(pressable(main ? RED : PART, dp(14), 0));
        click(b, r);
        add(b, main ? 20 : 10);
        if (main) b.requestFocus();
    }

    /** A setting in a card of its own: a switch for Off and On, else a row of choices. */
    void choice(String title, final String[] names, int now, String help, final Pick pick) {
        card();
        final LinearLayout r = line();
        TextView t = letters(title, 17, WHITE), more = letters(help, 14, GREY);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(ask(title, more));
        boolean onOff = names.length == 2 && names[0].equals("Off") && names[1].equals("On");
        if (onOff) {
            final Switch s = new Switch(this);
            s.setChecked(now == 1);
            s.setContentDescription(title);
            s.setMinHeight(dp(48));
            s.setPadding(dp(8), 0, 0, 0);
            s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { @Override public void onCheckedChanged(CompoundButton b, boolean on) { pick.at(on ? 1 : 0); } });
            r.addView(s);
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { s.toggle(); } });
            t.setMinHeight(dp(48));
            t.setGravity(Gravity.CENTER_VERTICAL);
        }
        add(r, 6);
        add(more, 2);
        if (!onOff) {
            LinearLayout row = line();
            row.setPadding(dp(4), dp(4), dp(4), dp(4));
            row.setBackground(shape(0xFF0E1012, dp(12), 0));
            final TextView[] all = new TextView[names.length];
            for (int i = 0; i < names.length; i++) {
                final int at = i;
                TextView b = all[i] = letters(names[i], 14, WHITE);
                b.setGravity(Gravity.CENTER);
                b.setMinHeight(dp(44));
                click(b, new Runnable() { @Override public void run() { mark(all, names, at); pick.at(at); } });
                row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            }
            mark(all, names, now);
            add(row, 8);
        }
        close();
    }

    /** A setting with a slider. It is saved when the finger leaves it, or at each step of a gamepad or keyboard. */
    void slider(String title, final int low, int high, final int step, int now, final String unit, String help, final Pick pick) {
        card();
        LinearLayout r = line();
        final TextView more = letters(help, 14, GREY), value = letters(now + unit, 16, WHITE);
        r.addView(letters(title, 17, WHITE), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(value);
        r.addView(ask(title, more));
        add(r, 6);
        add(more, 2);
        final SeekBar s = new SeekBar(this);
        s.setMax((high - low) / step);
        s.setProgress((now - low) / step);
        s.setKeyProgressIncrement(1);
        s.setContentDescription(title);
        s.setMinimumHeight(dp(48));
        s.setProgressTintList(ColorStateList.valueOf(RED));
        s.setThumbTintList(ColorStateList.valueOf(WHITE));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean finger;
            @Override public void onProgressChanged(SeekBar b, int at, boolean user) { value.setText((low + at * step) + unit); if (user && !finger) pick.at(low + at * step); }
            @Override public void onStartTrackingTouch(SeekBar b) { finger = true; }
            @Override public void onStopTrackingTouch(SeekBar b) { finger = false; pick.at(low + b.getProgress() * step); }
        });
        add(s, 4);
        close();
    }

    private void mark(TextView[] all, String[] names, int on) {
        for (int i = 0; i < all.length; i++) {
            all[i].setBackground(pressable(i == on ? RED : 0xFF0E1012, dp(9), 0));
            all[i].setTextColor(i == on ? Color.WHITE : GREY);
            all[i].setSelected(i == on);
            all[i].setContentDescription(names[i] + (i == on ? ", chosen" : ""));
        }
    }

    /** Two big fields side by side. */
    void tiles(String[] icons, String[] names, String[] under, Runnable[] r) {
        for (int i = 0; i < names.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int k = i; k < i + 2 && k < names.length; k++) {
                LinearLayout c = column();
                c.setPadding(dp(16), dp(16), dp(16), dp(16));
                c.setBackground(pressable(CARD, dp(16), LINE));
                c.addView(icon(icons[k], 0xFFE8594F, 26), new LinearLayout.LayoutParams(dp(26), dp(26)));
                TextView t = letters(names[k], 16, WHITE), u = letters(under[k], 13, DIM);
                t.setPadding(0, dp(12), 0, dp(2));
                c.addView(t); c.addView(u);
                c.setContentDescription(names[k] + ". " + under[k]);
                click(c, r[k]);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1);
                if (k > i) l.leftMargin = dp(12);
                row.addView(c, l);
            }
            add(row, 12);
        }
    }

    /** A line to press, with a value at its end. */
    void row(String name, String value, Runnable r) {
        LinearLayout l = line();
        l.setMinimumHeight(dp(52));
        l.setPadding(dp(8), dp(6), dp(4), dp(6));
        l.setBackground(pressable(CARD, dp(10), 0));
        l.addView(letters(name, 16, WHITE), new LinearLayout.LayoutParams(0, -2, 1));
        if (value != null) { TextView v = letters(value, 14, GREY); v.setGravity(Gravity.END); v.setPadding(dp(12), 0, dp(4), 0); l.addView(v, new LinearLayout.LayoutParams(-2, -2)); }
        l.addView(icon("i_next", DIM, 18), new LinearLayout.LayoutParams(dp(18), dp(18)));
        click(l, r);
        add(l, 2);
    }

    /** An achievement. Picture and name are blurred until the player has it or taps it (tap is null when there is nothing to hide). */
    void trophy(String name, String about, String note, Bitmap picture, boolean have, boolean open, Runnable tap) {
        LinearLayout r = line();
        r.setPadding(0, dp(8), 0, dp(4));
        ImageView v = new ImageView(this);
        if (picture == null) { v.setImageDrawable(icon("i_trophy", have ? GOLD : DIM, 24).getDrawable()); v.setPadding(dp(16), dp(16), dp(16), dp(16)); }
        else {
            v.setImageBitmap(have || open ? picture : blur(picture));
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (!have && !open) v.setColorFilter(0x55000000);
        }
        v.setBackground(shape(PART, dp(10), 0));
        v.setClipToOutline(true);
        r.addView(v, new LinearLayout.LayoutParams(dp(58), dp(58)));
        LinearLayout c = column();
        TextView t = letters(name, 16, have ? WHITE : GREY);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        if (tap != null && !open) {
            t.setLayerType(View.LAYER_TYPE_SOFTWARE, null); // the blur of letters needs this
            t.getPaint().setMaskFilter(new android.graphics.BlurMaskFilter(t.getTextSize() * .42f, android.graphics.BlurMaskFilter.Blur.NORMAL));
            t.setContentDescription("Hidden achievement");
        }
        c.addView(t);
        if (!about.isEmpty()) c.addView(letters(about, 14, have ? GREY : DIM));
        if (note != null) c.addView(letters(note, 13, GOLD));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
        l.leftMargin = dp(14);
        r.addView(c, l);
        if (have) { TextView d = letters("✓", 20, 0xFF7FC98B); d.setContentDescription("You have it"); r.addView(d); }
        if (tap != null) { r.setBackground(pressable(CARD, dp(10), 0)); click(r, tap); }
        add(r, 2);
    }

    private static Bitmap blur(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 7, 7, true);
        for (int n : new int[] {14, 28, 56, 112, 224}) s = Bitmap.createScaledBitmap(s, n, n, true);
        return s;
    }

    EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setTextSize(16); e.setTextColor(WHITE); e.setHintTextColor(DIM); e.setSingleLine(true); e.setInputType(type);
        e.setTypeface(android.graphics.Typeface.DEFAULT);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setMinHeight(dp(52)); e.setPadding(dp(14), 0, dp(14), 0);
        e.setBackground(shape(0xFF0E1012, dp(12), LINE));
        add(e, 10);
        return e;
    }

    void add(View v, int above) {
        LinearLayout.LayoutParams l = v.getLayoutParams() instanceof LinearLayout.LayoutParams ? (LinearLayout.LayoutParams) v.getLayoutParams() : new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(above);
        into.addView(v, l);
    }

    // ---- small parts

    /** The round "?". It opens and closes the text below. */
    private View ask(final String name, final TextView more) {
        final TextView q = letters("?", 15, GREY);
        q.setGravity(Gravity.CENTER);
        android.graphics.drawable.InsetDrawable d = new android.graphics.drawable.InsetDrawable(pressable(PART, dp(15), 0), dp(9));
        q.setBackground(d);
        q.setPadding(0, 0, 0, 0);
        q.setContentDescription("Explain " + name);
        q.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        more.setVisibility(View.GONE);
        more.setPadding(0, 0, 0, dp(6));
        click(q, new Runnable() { @Override public void run() {
            boolean open = more.getVisibility() != View.VISIBLE;
            TransitionManager.beginDelayedTransition(page, new TransitionSet().addTransition(new ChangeBounds()).addTransition(new Fade()).setDuration(160));
            more.setVisibility(open ? View.VISIBLE : View.GONE);
            q.setTextColor(open ? Color.WHITE : GREY);
            q.setSelected(open);
            if (open) more.announceForAccessibility(more.getText());
        } });
        return q;
    }

    TextView letters(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setLineSpacing(0, 1.12f);
        return t;
    }

    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout line() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    private ImageView icon(String name, int color, int size) {
        ImageView v = new ImageView(this);
        v.setImageResource(getResources().getIdentifier(name, "drawable", getPackageName()));
        v.getDrawable().mutate().setTint(color);
        return v;
    }

    private static void click(View v, final Runnable r) {
        v.setFocusable(true);
        v.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { r.run(); } });
    }

    private Drawable shape(int color, int round, int edge) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(round);
        if (edge != 0) g.setStroke(Math.max(1, dp(1)), edge);
        return g;
    }

    /** With a white edge while a gamepad or keyboard stands on it. */
    private Drawable pressable(int color, int round, int edge) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable f = (GradientDrawable) shape(color, round, 0);
        f.setStroke(dp(2), 0xFFF2F2F2);
        s.addState(new int[] {android.R.attr.state_focused}, f);
        s.addState(new int[0], shape(color, round, edge));
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), s, shape(Color.WHITE, round, 0));
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
