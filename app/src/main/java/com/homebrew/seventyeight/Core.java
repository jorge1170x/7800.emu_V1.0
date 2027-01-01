package com.homebrew.seventyeight;
import android.graphics.Bitmap;

final class Core {
    static { System.loadLibrary("frontend"); }
    static native int[] load(String rom, String dir);
    static native int run(int buttons, short[] audio);
    static native int frame(Bitmap target);
    static native boolean state(String path, boolean save);
    static native void close();
}
