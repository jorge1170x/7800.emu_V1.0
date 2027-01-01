package com.homebrew.seventyeight;
import android.app.Activity;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.media.*;
import android.os.Bundle;
import android.view.*;
import android.widget.Toast;
import java.io.*;

public final class MainActivity extends Activity implements InputManager.InputDeviceListener {
    private boolean hadPad;
    private ConsoleView view;
    private File rom, saved;
    private Thread thread;
    private volatile boolean running;
    private volatile int keys, hat, request; // request: 1 save, 2 restore

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        rom = new File(getFilesDir(), "game.a78");
        saved = new File(getFilesDir(), "state.bin");
        view = new ConsoleView(this, i -> {
            if (i == 0) {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("*/*");
                startActivityForResult(pick, 1);
            } else request = i;
        });
        setContentView(view);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override protected void onResume() {
        super.onResume();
        ((InputManager) getSystemService(INPUT_SERVICE)).registerInputDeviceListener(this, null);
        checkControllers();
        start();
    }

    @Override protected void onPause() {
        ((InputManager) getSystemService(INPUT_SERVICE)).unregisterInputDeviceListener(this);
        keys = hat = 0;
        stop();
        super.onPause();
    }

    @Override public void onInputDeviceAdded(int id) { checkControllers(); }
    @Override public void onInputDeviceChanged(int id) { checkControllers(); }
    @Override public void onInputDeviceRemoved(int id) { checkControllers(); }

    // Acts only when a controller arrives or leaves, so a manual Hide or show sticks.
    private void checkControllers() {
        boolean pad = false;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int s = d.getSources();
            pad |= (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        }
        if (pad != hadPad) {
            hadPad = pad;
            keys = hat = 0;
            view.setHidden(pad);
        }
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        stop();
        File temp = new File(getFilesDir(), "incoming");
        try (InputStream in = getContentResolver().openInputStream(data.getData());
             OutputStream out = new FileOutputStream(temp)) {
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                if ((total += n) > 4 << 20) throw new IOException("File is too large to be a 7800 game");
                out.write(buf, 0, n);
            }
        } catch (IOException e) {
            toast("Couldn't read that file: " + e.getMessage());
            start();
            return;
        }
        if (temp.renameTo(rom)) saved.delete();
        start();
    }

    private void start() {
        if (running || !rom.exists()) return;
        running = true;
        thread = new Thread(this::emulate);
        thread.start();
    }

    private void stop() {
        running = false;
        if (thread != null) try { thread.join(); } catch (InterruptedException ignored) { }
        thread = null;
    }

    // The core stays loaded across pauses so progress is kept.
    private String loadedStamp;
    private int[] av;

    private void emulate() {
        String stamp = rom.lastModified() + ":" + rom.length();
        if (!stamp.equals(loadedStamp)) {
            av = Core.load(rom.getPath(), getFilesDir().getPath());
            loadedStamp = av == null ? null : stamp;
            if (av == null) {
                view.frameSize = 0;
                view.message = "That game didn't load. Try a .a78 file";
                view.postInvalidate();
                return;
            }
        }
        int rate = Math.max(8000, Math.min(48000, av[1]));
        int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, rate / 5), AudioTrack.MODE_STREAM);
        track.play();
        short[] audio = new short[16384];
        long frame = 1_000_000_000_000L / Math.max(1000, av[0]), next = System.nanoTime();
        while (running) {
            int want = request;
            if (want != 0) {
                request = 0;
                boolean ok = Core.state(saved.getPath(), want == 1);
                toast(ok ? (want == 1 ? "Game saved" : "Game restored")
                         : (want == 1 ? "Couldn't save the game" : "No saved game to restore"));
            }
            int n = Core.run(view.touch | keys | hat, audio);
            synchronized (view.screen) { view.frameSize = Core.frame(view.screen); }
            view.postInvalidate();
            track.write(audio, 0, n);
            next += frame;
            long wait = next - System.nanoTime();
            if (wait > 0) try { Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000)); }
                catch (InterruptedException e) { break; }
            else if (wait < -100_000_000) next = System.nanoTime();
        }
        track.release();
    }

    private void toast(String s) { runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show()); }

    private static int map(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return ConsoleView.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return ConsoleView.DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return ConsoleView.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return ConsoleView.RIGHT;
            case KeyEvent.KEYCODE_BUTTON_A: return ConsoleView.FIRE1;
            case KeyEvent.KEYCODE_BUTTON_B: return ConsoleView.FIRE2;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return ConsoleView.SELECT;
            case KeyEvent.KEYCODE_BUTTON_START: return ConsoleView.PAUSE;
            case KeyEvent.KEYCODE_BUTTON_Y: return ConsoleView.RESET;
            default: return 0;
        }
    }
    @Override public boolean onKeyDown(int c, KeyEvent e) {
        int m = map(c); keys |= m; return m != 0 || super.onKeyDown(c, e);
    }
    @Override public boolean onKeyUp(int c, KeyEvent e) {
        int m = map(c); keys &= ~m; return m != 0 || super.onKeyUp(c, e);
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK)
            return super.onGenericMotionEvent(e);
        float x = e.getAxisValue(MotionEvent.AXIS_X) + e.getAxisValue(MotionEvent.AXIS_HAT_X);
        float y = e.getAxisValue(MotionEvent.AXIS_Y) + e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        hat = (x < -.5f ? ConsoleView.LEFT : x > .5f ? ConsoleView.RIGHT : 0)
                | (y < -.5f ? ConsoleView.UP : y > .5f ? ConsoleView.DOWN : 0);
        return true;
    }
}
