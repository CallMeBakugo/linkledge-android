package app.linkledge.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.WindowInsetsController;

enum Palette {
    HACKERMAN("hackerman", "Hackerman", R.style.Hackerman),
    GREEN("green", "Green", R.style.Green),
    CATPPUCCIN("catppuccin", "Catppuccin", R.style.Catppuccin);

    private final String key, label;
    private final int style;

    Palette(String key, String label, int style) {
        this.key = key;
        this.label = label;
        this.style = style;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
    }

    static Palette read(Context context) {
        String key = preferences(context).getString("theme", HACKERMAN.key);
        for (Palette palette : values()) if (palette.key.equals(key)) return palette;
        return HACKERMAN;
    }

    void choose(Activity activity, Runnable refresh) {
        Palette[] options = values();
        String[] labels = new String[options.length];
        for (int i = 0; i < options.length; i++) labels[i] = options[i].label;
        new AlertDialog.Builder(activity).setTitle("Theme")
                .setSingleChoiceItems(labels, ordinal(), (dialog, which) -> {
                    dialog.dismiss();
                    Palette selected = options[which];
                    if (selected == this) return;
                    preferences(activity).edit().putString("theme", selected.key).apply();
                    refresh.run();
                }).setNegativeButton("Cancel", null).show();
    }

    void apply(Activity activity) {
        // Replace the entire style so Green never inherits dark-only attributes.
        var theme = activity.getResources().newTheme();
        theme.applyStyle(style, true);
        activity.getTheme().setTo(theme);
    }

    void applyBars(Activity activity) {
        var controller = activity.getWindow().getInsetsController();
        if (controller == null) return;
        boolean light = this == GREEN && activity.getResources().getBoolean(R.bool.light_bars);
        int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        controller.setSystemBarsAppearance(light ? bars : 0, bars);
    }
}
