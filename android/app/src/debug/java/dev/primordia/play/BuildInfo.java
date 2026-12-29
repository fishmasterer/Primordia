package dev.primordia.play;

import android.content.Context;

final class BuildInfo {
    static final boolean DEBUG = true;

    /** A pretend network's address, for tests: {@code adb shell setprop debug.primordia.control http://10.0.2.2:9000}. */
    static String control(Context context) {
        try {
            Process p = new ProcessBuilder("getprop", "debug.primordia.control").start();
            return new String(p.getInputStream().readAllBytes()).trim();
        } catch (java.io.IOException e) {
            return "";
        }
    }
}
