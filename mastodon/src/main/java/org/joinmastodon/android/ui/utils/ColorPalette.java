package org.joinmastodon.android.ui.utils;

import static org.joinmastodon.android.GlobalUserPreferences.ThemePreference;
import static org.joinmastodon.android.GlobalUserPreferences.trueBlackTheme;
import static org.joinmastodon.android.api.session.AccountLocalPreferences.ColorPreference.*;

import android.content.Context;
import android.content.res.Resources;

import androidx.annotation.StyleRes;

import org.joinmastodon.android.GlobalUserPreferences;
import org.joinmastodon.android.R;
import org.joinmastodon.android.api.session.AccountLocalPreferences;

import java.util.Map;

public class ColorPalette {
    public static final Map<AccountLocalPreferences.ColorPreference, ColorPalette> palettes = Map.ofEntries(
            Map.entry(MATERIAL3, new ColorPalette(R.style.ColorPalette_Material3)
                    .dark(R.style.ColorPalette_Material3_Dark, R.style.ColorPalette_Material3_AutoLightDark)),
            Map.entry(PURPLE, new ColorPalette(R.style.ColorPalette_Purple)),
            Map.entry(PINK, new ColorPalette(R.style.ColorPalette_Pink)),
            Map.entry(GREEN, new ColorPalette(R.style.ColorPalette_Green)),
            Map.entry(BLUE, new ColorPalette(R.style.ColorPalette_Blue)),
            Map.entry(BROWN, new ColorPalette(R.style.ColorPalette_Brown)),
            Map.entry(RED, new ColorPalette(R.style.ColorPalette_Red)),
            Map.entry(YELLOW, new ColorPalette(R.style.ColorPalette_Yellow)),
            Map.entry(WHITE, new ColorPalette(R.style.ColorPalette_White)),
            Map.entry(GRUVBOX, ColorPalette.pairedFullTheme(R.style.ColorPalette_GruvboxLight, R.style.ColorPalette_GruvboxDark)),
            Map.entry(NORD, ColorPalette.pairedFullTheme(R.style.ColorPalette_NordLight, R.style.ColorPalette_Nord)),
            Map.entry(DRACULA, ColorPalette.pairedFullTheme(R.style.ColorPalette_DraculaLight, R.style.ColorPalette_Dracula)),
            Map.entry(CATPPUCCIN, ColorPalette.pairedFullTheme(R.style.ColorPalette_CatppuccinLatte, R.style.ColorPalette_CatppuccinMocha)),
            Map.entry(SOLARIZED, ColorPalette.pairedFullTheme(R.style.ColorPalette_SolarizedLight, R.style.ColorPalette_SolarizedDark)),
            Map.entry(TOKYO_NIGHT, ColorPalette.pairedFullTheme(R.style.ColorPalette_TokyoNightLight, R.style.ColorPalette_TokyoNight))
    );

    private @StyleRes int base;
    private @StyleRes int autoDark;
    private @StyleRes int light;
    private @StyleRes int dark;
    private @StyleRes int black;
    private @StyleRes int autoBlack;
    private boolean fullTheme;

    public ColorPalette(@StyleRes int baseRes) { base = baseRes; }

    public ColorPalette(@StyleRes int lightRes, @StyleRes int darkRes, @StyleRes int autoDarkRes, @StyleRes int blackRes, @StyleRes int autoBlackRes) {
        light = lightRes;
        dark = darkRes;
        autoDark = autoDarkRes;
        black = blackRes;
        autoBlack = autoBlackRes;
    }

    public static ColorPalette pairedFullTheme(@StyleRes int lightRes, @StyleRes int darkRes) {
        ColorPalette palette = new ColorPalette(0);
        palette.light = lightRes;
        palette.dark = darkRes;
        palette.fullTheme = true;
        return palette;
    }

    public boolean isFullTheme() { return fullTheme; }

    public ColorPalette light(@StyleRes int res) { light = res; return this; }
    public ColorPalette dark(@StyleRes int res, @StyleRes int auto) { dark = res; autoDark = auto; return this; }
    public ColorPalette black(@StyleRes int res, @StyleRes int auto) { black = res; autoBlack = auto; return this; }

    public void apply(Context context) {
        apply(context, GlobalUserPreferences.theme);
    }

    public void apply(Context context, ThemePreference theme) {
        if (!((dark != 0 && autoDark != 0) || (black != 0 && autoBlack != 0) || light != 0 || base != 0)) {
            throw new IllegalStateException("Invalid color scheme definition");
        }

        Resources.Theme t = context.getTheme();
        t.applyStyle(R.style.ColorPalette_Fallback, true);

        if (fullTheme) {
            boolean isDark = UiUtils.isDarkTheme(null, theme);
            t.applyStyle(isDark ? dark : light, true);
            return;
        }

        if (base != 0) t.applyStyle(base, true);
        if (light != 0 && theme.equals(ThemePreference.LIGHT)) {
            t.applyStyle(light, true);
        } else if (theme.equals(ThemePreference.DARK)) {
            t.applyStyle(R.style.ColorPalette_Dark, true);
            if (trueBlackTheme) t.applyStyle(R.style.ColorPalette_Dark_TrueBlack, true);
            if (dark != 0 && !trueBlackTheme) t.applyStyle(dark, true);
            else if (black != 0 && trueBlackTheme) t.applyStyle(black, true);
        } else if (theme.equals(ThemePreference.AUTO)) {
            t.applyStyle(R.style.ColorPalette_AutoLightDark, true);
            if (trueBlackTheme) t.applyStyle(R.style.ColorPalette_AutoLightDark_TrueBlack, true);
            if (autoDark != 0 && !trueBlackTheme) t.applyStyle(autoDark, true);
            else if (autoBlack != 0 && trueBlackTheme) t.applyStyle(autoBlack, true);
        }
    }
}
