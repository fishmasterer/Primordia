package dev.primordia.play;

import android.content.Context;

final class BuildInfo {
    static final boolean DEBUG = false;

    /** Always the real network. */
    static String control(Context context) { return ""; }
}
