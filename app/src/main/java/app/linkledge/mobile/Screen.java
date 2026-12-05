package app.linkledge.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

final class Screen {
    final Activity a;
    LinearLayout root;
    final int ink, muted, accent, paper, line, surface, onAccent, error;
    static final int FULL = -1, WRAP = -2;
    Screen(Activity a) {
        this.a = a;
        ink = a.getColor(R.color.ink); muted = a.getColor(R.color.muted);
        accent = a.getColor(R.color.accent); paper = a.getColor(R.color.paper);
        surface = a.getColor(R.color.surface); line = a.getColor(R.color.line);
        onAccent = a.getColor(R.color.on_accent); error = a.getColor(R.color.error);
    }
    int dp(int n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
    LinearLayout column() {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    LinearLayout row() {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }
    void pad(View v, int x, int y) { v.setPadding(dp(x), dp(y), dp(x), dp(y)); }
    void start() {
        root = column();
        root.setBackgroundColor(paper);
        root.setFocusableInTouchMode(true);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        a.getWindow().setDecorFitsSystemWindows(false);
        a.setContentView(root);
        root.requestApplyInsets();
    }
    LinearLayout top(Runnable menuAction) {
        LinearLayout bar = row();
        pad(bar, 16, 4);
        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.ribbon);
        icon.setBackground(shape(a.getColor(R.color.icon_bg), 8, false));
        bar.addView(icon, dp(31), dp(31));
        TextView brand = text("Linkledge", 18, ink);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pad(brand, 10, 0);
        bar.addView(brand, new LinearLayout.LayoutParams(0, WRAP, 1));
        if (menuAction != null) {
            Button menu = button("⋮", false);
            menu.setTextSize(24);
            menu.setContentDescription("Bookmark options");
            bar.addView(menu, dp(48), WRAP);
            menu.setOnClickListener(v -> menuAction.run());
        }
        bar.setMinimumHeight(dp(57));
        root.addView(bar, FULL, WRAP);
        rule(root);
        return bar;
    }
    TextView text(String value, int sp, int color) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }
    void heading(LinearLayout parent, String title) {
        TextView h = text(title, 34, ink);
        h.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        h.setAccessibilityHeading(true);
        parent.addView(h, FULL, WRAP);
    }
    void gap(LinearLayout parent, int n) { parent.addView(new View(a), 1, dp(n)); }
    void rule(LinearLayout parent) {
        View rule = new View(a);
        rule.setBackgroundColor(line);
        parent.addView(rule, FULL, dp(1));
    }
    LinearLayout form(String title) {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        root.addView(scroll, FULL, FULL);
        LinearLayout page = column();
        pad(page, 22, 24);
        scroll.addView(page);
        heading(page, title);
        gap(page, 24);
        return page;
    }
    GradientDrawable shape(int color, int radius, boolean border) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        if (border) g.setStroke(dp(1), line);
        return g;
    }
    Button button(String title, boolean primary) {
        Button b = new Button(a);
        b.setText(title);
        b.setAllCaps(false);
        b.setTextColor(primary ? onAccent : accent);
        b.setTextSize(15);
        b.setLetterSpacing(0);
        b.setMinimumWidth(0); b.setMinWidth(0);
        b.setMinimumHeight(dp(48)); b.setMinHeight(dp(48));
        b.setStateListAnimator(null);
        pad(b, 14, 4);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x327F9F89),
                shape(primary ? accent : paper, 12, false), null));
        return b;
    }
    EditText field(LinearLayout parent, String label, String hint, int type, String initial) {
        TextView caption = text(label, 14, muted);
        parent.addView(caption);
        gap(parent, 7);
        EditText f = new EditText(a);
        f.setId(View.generateViewId());
        caption.setLabelFor(f.getId());
        f.setSingleLine(true);
        f.setInputType(type);
        f.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        f.setTextColor(ink); f.setHintTextColor(muted); f.setTextSize(16);
        f.setBackground(shape(surface, 10, true));
        f.setSelectAllOnFocus(false);
        f.setMinimumHeight(dp(50)); pad(f, 13, 10);
        f.setHint(hint);
        f.setText(initial); f.setSelection(f.length());
        f.setSaveEnabled(false);
        f.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        parent.addView(f, FULL, WRAP);
        gap(parent, 16);
        return f;
    }
    TextView status(LinearLayout p) {
        TextView t = text("", 15, error);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        t.setVisibility(View.GONE);
        p.addView(t);
        return t;
    }
    void say(TextView t, String message) {
        t.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        t.setText(message); t.setPadding(0, 0, 0, dp(12));
    }
    void rowText(LinearLayout row, String name, String url) {
        TextView title = (TextView)row.getChildAt(0);
        TextView address = (TextView)row.getChildAt(1);
        title.setText(name); address.setText(url);
    }
    LinearLayout bookmarkRow() {
        LinearLayout item = column();
        pad(item, 22, 14);
        TextView title = text("", 17, ink);
        title.setMaxLines(2); title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        item.addView(title);
        TextView address = text("", 13, muted);
        address.setPadding(0, dp(5), 0, 0);
        address.setSingleLine(); address.setEllipsize(TextUtils.TruncateAt.END);
        address.setTextDirection(View.TEXT_DIRECTION_LTR);
        item.addView(address);
        return item;
    }
}
