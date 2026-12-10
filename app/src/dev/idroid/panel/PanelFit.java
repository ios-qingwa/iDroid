// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.Context;

/**
 * How the picture iOS draws is put on the screen: as large as fits in the middle (the screen's
 * own shape around it), as large as covers it (the picture's edges are cut off), or exactly
 * over it (the picture is stretched to the screen's shape). iOS draws at the size of its own
 * screen (1170 by 2532), which is not the shape of this phone's screen, so the picture is
 * either smaller than the screen (with the screen's own edges around it), or larger (with its
 * own edges cut off), or stretched (with neither, but not the shape iOS drew). The choice is
 * kept, and the settings change it.
 */
final class PanelFit {
    /** As large as fits, in the middle: the whole picture, the screen's shape around it. */
    static final int FIT = 0;
    /** As large as covers the screen: no bars, the picture's edges cut off. */
    static final int FILL = 1;
    /** Exactly over the screen: no bars, the picture stretched to the screen's shape. */
    static final int STRETCH = 2;

    private static final String PREFS = "panel";
    private static final String KEY = "fit";

    /** The choice kept: STRETCH where there is none. */
    static int get(Context c) {
        try {
            int mode = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, STRETCH);
            return mode == FIT || mode == FILL ? mode : STRETCH;
        } catch (RuntimeException e) {
            return STRETCH;
        }
    }

    static void set(Context c, int mode) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, mode).apply();
    }

    private PanelFit() {}
}
