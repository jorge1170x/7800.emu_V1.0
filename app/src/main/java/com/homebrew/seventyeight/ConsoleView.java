package com.homebrew.seventyeight;
import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;

/** Black shell, brushed-metal switch deck, joystick and two side-by-side fire buttons. */
final class ConsoleView extends View {
    // libretro button bits
    static final int FIRE1 = 1, SELECT = 1 << 2, PAUSE = 1 << 3, UP = 1 << 4, DOWN = 1 << 5,
            LEFT = 1 << 6, RIGHT = 1 << 7, FIRE2 = 1 << 8, RESET = 1 << 9, LDIFF = 1 << 10, RDIFF = 1 << 11;
    private static final String[] NAMES = {"Load", "Save", "Restore", "Left diff", "Right diff", "Select", "Pause", "Reset"};
    private static final int[] BITS = {0, 0, 0, LDIFF, RDIFF, SELECT, PAUSE, RESET};

    interface Menu { void choose(int index); }

    final Bitmap screen = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888);
    volatile int frameSize, touch;
    String message = "Press Load and choose a game";
    private final Menu menu;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), video = new Paint();
    private final RectF[] keys = new RectF[8];
    private final RectF tv = new RectF(), a = new RectF(), b = new RectF();
    private final RectF stick = new RectF();
    private boolean portrait;
    private float sx, sy, sr, knobX, knobY, u, deck;

    ConsoleView(Context c, Menu m) {
        super(c);
        menu = m;
        for (int i = 0; i < 8; i++) keys[i] = new RectF();
    }

    private final RectF hide = new RectF();
    private boolean hidden, swallow;

    void setHidden(boolean h) {
        hidden = h;
        touch = 0;
        knobX = knobY = 0;
        if (getWidth() > 0) onSizeChanged(getWidth(), getHeight(), getWidth(), getHeight());
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        portrait = h > w;
        touch = 0;
        knobX = knobY = 0;
        u = (portrait ? w : h) / 100f;
        float r;
        if (portrait) {
            deck = h - 31 * u;
            float th = Math.min((w - 4 * u) * 3 / 4, deck - 56 * u), tw = th * 4 / 3;
            tv.set((w - tw) / 2, 14 * u, (w + tw) / 2, 14 * u + th);
            float mid = (tv.bottom + deck - 3 * u) / 2;
            sr = Math.min(22 * u, (deck - 3 * u - tv.bottom) * .42f);
            sx = 25 * u; sy = mid;
            stick.set(0, tv.bottom, w / 2f, deck - 3 * u);
            r = Math.min(11 * u, sr / 2);
            fires(75 * u, mid, r);
            for (int i = 0; i < 8; i++) {
                float x = (i % 4) * 25 * u, y = deck + (3 + (i / 4) * 14) * u;
                keys[i].set(x + u, y, x + 24 * u, y + 12 * u);
            }
        } else {
            deck = 81 * u;
            float tw = Math.min(74 * u * 4 / 3, w * .56f), th = tw * 3 / 4;
            tv.set((w - tw) / 2, 3 * u, (w + tw) / 2, 3 * u + th);
            float side = tv.left;
            sx = side / 2; sy = 56 * u; sr = Math.min(side * .4f, 22 * u);
            stick.set(0, 0, side, deck - 3 * u);
            r = Math.min(side * .2f, 11 * u);
            fires(w - side / 2, 52 * u, r);
            for (int i = 0; i < 8; i++)
                keys[i].set(i * w / 8f + u, 84 * u, (i + 1) * w / 8f - u, 97 * u);
        }
        if (portrait) hide.set(79 * u, 2 * u, 98 * u, 11 * u);
        else hide.set(w - 21 * u, 3 * u, w - 3 * u, 12 * u);
        if (hidden) {
            float tw = Math.min(w, h * 4f / 3), th = tw * 3 / 4;
            tv.set((w - tw) / 2, (h - th) / 2, (w + tw) / 2, (h + th) / 2);
        }
    }

    private void fires(float cx, float cy, float r) {
        a.set(cx - 2.2f * r, cy + 6 * u - r, cx - .2f * r, cy + 6 * u + r);
        b.set(cx + .2f * r, cy - 6 * u - r, cx + 2.2f * r, cy - 6 * u + r);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth();
        c.drawColor(Color.BLACK);
        if (hidden) {
            int frame = frameSize;
            if (frame != 0) {
                synchronized (screen) {
                    c.drawBitmap(screen, new Rect(0, 0, frame >> 16, frame & 0xffff), tv, video);
                }
            } else {
                p.setColor(0xffd8d8d4);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(5 * u);
                c.drawText(message, tv.centerX(), tv.centerY(), p);
                c.drawText("Tap to show controls", tv.centerX(), tv.centerY() + 8 * u, p);
            }
            return;
        }
        // brushed metal deck
        p.setShader(new LinearGradient(0, deck, 0, getHeight(), 0xffd8d8d4, 0xff77787a, Shader.TileMode.CLAMP));
        c.drawRect(0, deck, w, getHeight(), p);
        p.setShader(null);
        p.setStrokeWidth(1);
        p.setColor(0x30000000);
        for (float y = deck; y < getHeight(); y += 3) c.drawLine(0, y, w, y, p);
        int[] stripes = {0xffc8362b, 0xffe2702a, 0xffe8b23a};
        for (int i = 0; i < 3; i++) {
            p.setColor(stripes[i]);
            c.drawRect(0, deck + (i - 3) * u, w, deck + (i - 2.4f) * u, p);
        }
        // picture
        p.setColor(0xff2a2a2c);
        c.drawRect(tv.left - u, tv.top - u, tv.right + u, tv.bottom + u, p);
        p.setColor(Color.BLACK);
        c.drawRect(tv, p);
        int size = frameSize;
        if (size != 0) {
            synchronized (screen) {
                c.drawBitmap(screen, new Rect(0, 0, size >> 16, size & 0xffff), tv, video);
            }
        }
        p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(5 * u);
        p.setColor(0xffd8d8d4);
        if (size == 0) c.drawText(message, tv.centerX(), tv.centerY(), p);
        c.drawText("7800.emu", portrait ? w / 2f : sx, portrait ? 9 * u : 12 * u, p);
        p.setColor(0xff161618);
        c.drawRoundRect(hide, u, u, p);
        p.setColor(0xffeeeeea);
        p.setTextSize(4 * u);
        c.drawText("Hide", hide.centerX(), hide.centerY() + 1.4f * u, p);
        p.setColor(0xffd8d8d4);
        // joystick
        p.setColor(0xff1d1d1f); c.drawRoundRect(new RectF(sx - sr, sy - sr, sx + sr, sy + sr), 3 * u, 3 * u, p);
        p.setColor(0xff3a3a3d); c.drawCircle(sx, sy, sr * .72f, p);
        p.setColor(0xff0c0c0d); c.drawCircle(sx + knobX, sy + knobY, sr * .42f, p);
        p.setColor(0xff55565a); c.drawCircle(sx + knobX, sy + knobY, sr * .2f, p);
        fire(c, a, (touch & FIRE1) != 0, "1");
        fire(c, b, (touch & FIRE2) != 0, "2");
        // console switches
        p.setTextSize((portrait ? 4.5f : 3.6f) * u);
        for (int i = 0; i < 8; i++) {
            boolean down = BITS[i] != 0 && (touch & BITS[i]) != 0;
            p.setColor(down ? 0xffc8362b : 0xff161618);
            c.drawRoundRect(keys[i], u, u, p);
            p.setColor(0xffeeeeea);
            c.drawText(NAMES[i], keys[i].centerX(), keys[i].centerY() + 1.3f * u, p);
        }
    }

    private void fire(Canvas c, RectF r, boolean down, String label) {
        p.setColor(0xff2a2a2c); c.drawOval(r, p);
        p.setColor(down ? 0xffff7a52 : 0xffc8362b);
        c.drawCircle(r.centerX(), r.centerY(), r.width() * .38f, p);
        p.setColor(Color.WHITE); p.setTextSize(5 * u);
        c.drawText(label, r.centerX(), r.centerY() + 1.8f * u, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked(), bits = 0;
        // The tap that shows the controls, or hides them, presses nothing else.
        if (action == MotionEvent.ACTION_DOWN) {
            swallow = hidden || hide.contains(e.getX(), e.getY());
            if (swallow) setHidden(!hidden);
        }
        if (swallow) return true;
        knobX = knobY = 0;
        for (int i = 0; i < e.getPointerCount(); i++) {
            if (action == MotionEvent.ACTION_CANCEL || (i == e.getActionIndex()
                    && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP))) continue;
            float x = e.getX(i), y = e.getY(i), dx = x - sx, dy = y - sy;
            if (stick.contains(x, y)) {
                float dead = sr * .25f;
                if (dx < -dead) bits |= LEFT;
                if (dx > dead) bits |= RIGHT;
                if (dy < -dead) bits |= UP;
                if (dy > dead) bits |= DOWN;
                knobX = Math.max(-sr * .4f, Math.min(sr * .4f, dx));
                knobY = Math.max(-sr * .4f, Math.min(sr * .4f, dy));
            }
            if (a.contains(x, y)) bits |= FIRE1;
            if (b.contains(x, y)) bits |= FIRE2;
            for (int k = 0; k < 8; k++) if (keys[k].contains(x, y)) bits |= BITS[k];
        }
        if (action == MotionEvent.ACTION_DOWN)
            for (int k = 0; k < 3; k++) if (keys[k].contains(e.getX(), e.getY())) menu.choose(k);
        touch = bits;
        invalidate();
        return true;
    }
}
