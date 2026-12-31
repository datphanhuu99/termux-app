package com.termux.app.sysinfo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.termux.R;

/** TMX-109: small draggable pill ("🌡 62°"). Tap = sheet, long press = hide for this machine, release snaps to the nearest edge. */
final class SysInfoButton extends TextView {
    /** Semi-transparent while untouched so terminal text below stays readable. */
    private static final float IDLE_ALPHA = 0.5f;
    private final SysInfoPrefs prefs;
    private final Runnable onTap;
    private final Runnable onHide;
    private final int slop;
    private float downX, downY, startTx, startTy;
    private boolean dragging;
    private boolean longPressed;
    private final Runnable longPress = this::onLongPress;

    @SuppressLint("ClickableViewAccessibility")
    SysInfoButton(Context context, SysInfoPrefs prefs, Runnable onTap, Runnable onHide) {
        super(context);
        this.prefs = prefs;
        this.onTap = onTap;
        this.onHide = onHide;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        int target = getResources().getDimensionPixelSize(R.dimen.terminal_ui_touch_target);
        int gap = getResources().getDimensionPixelSize(R.dimen.terminal_ui_gap);
        setMinHeight(target);
        setMinWidth(target);
        setGravity(Gravity.CENTER);
        setPadding(gap * 2, 0, gap * 2, 0);
        setTextSize(13);
        setTextColor(ContextCompat.getColor(context, R.color.terminal_ui_text));
        setBackgroundResource(R.drawable.terminal_ui_pill);
        setElevation(getResources().getDimension(R.dimen.terminal_ui_floating_elevation));
        setContentDescription(context.getString(R.string.sysinfo_button_description));
        setAlpha(IDLE_ALPHA);
        setVisibility(GONE);
        setOnTouchListener((v, event) -> touch(event));
    }

    private void onLongPress() {
        if (dragging) return;
        longPressed = true;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        onHide.run();
    }

    void attachTo(ViewGroup parent) {
        if (getParent() == parent) return;
        parent.addView(this, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        parent.post(this::restorePosition);
    }

    /** @param loading true while waiting for the first sample; false + null info = offline. */
    void render(SysInfo info, boolean unsupported, boolean loading) {
        String text;
        int color = R.color.terminal_ui_text;
        if (unsupported) {
            text = getContext().getString(R.string.sysinfo_unsupported);
        } else if (info == null) {
            text = loading ? getContext().getString(R.string.sysinfo_button_loading)
                : getContext().getString(R.string.sysinfo_lost_short);
        } else if (info.cpuTemp != null) {
            text = getContext().getString(R.string.sysinfo_button_temp, Math.round(info.cpuTemp));
        } else if (info.cpuPercent != null) {
            text = getContext().getString(R.string.sysinfo_button_cpu, Math.round(info.cpuPercent));
        } else {
            text = SysInfoFormat.DASH;
        }
        if (info != null && !unsupported) {
            switch (info.level()) {
                case OK: color = R.color.terminal_ui_temp_ok; break;
                case WARN: color = R.color.terminal_ui_temp_warn; break;
                case HOT: color = R.color.terminal_ui_temp_hot; break;
                default: break;
            }
        }
        setTextColor(ContextCompat.getColor(getContext(), color));
        setText(text);
        setContentDescription(getContext().getString(R.string.sysinfo_button_description_value, text));
    }

    private boolean touch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                startTx = getTranslationX();
                startTy = getTranslationY();
                dragging = false;
                longPressed = false;
                setAlpha(1f);
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    dragging = true;
                    removeCallbacks(longPress);
                }
                if (dragging) {
                    setTranslationX(clampX(startTx + dx));
                    setTranslationY(clampY(startTy + dy));
                }
                return true;
            case MotionEvent.ACTION_UP:
                setAlpha(IDLE_ALPHA);
                removeCallbacks(longPress);
                if (dragging) snap();
                else if (!longPressed) onTap.run();
                return true;
            case MotionEvent.ACTION_CANCEL:
                setAlpha(IDLE_ALPHA);
                removeCallbacks(longPress);
                if (dragging) snap();
                return true;
            default:
                return true;
        }
    }

    private float clampX(float x) {
        return Math.max(0, Math.min(x, parentWidth() - getWidth()));
    }

    private float clampY(float y) {
        return Math.max(0, Math.min(y, bottomLimit() - getHeight()));
    }

    private int parentWidth() { return ((View) getParent()).getWidth(); }

    /** Lowest usable y: the top of the extra keys bar when shown, so the pill never covers it. */
    private int bottomLimit() {
        View parent = (View) getParent();
        View keys = parent.findViewById(R.id.terminal_toolbar_view_pager);
        if (keys == null || keys.getVisibility() != VISIBLE || keys.getHeight() == 0) return parent.getHeight();
        int[] k = new int[2];
        int[] p = new int[2];
        keys.getLocationOnScreen(k);
        parent.getLocationOnScreen(p);
        return Math.max(getHeight(), Math.min(parent.getHeight(), k[1] - p[1]));
    }

    private int parentHeight() { return ((View) getParent()).getHeight(); }

    private void snap() {
        boolean right = getTranslationX() + getWidth() / 2f > parentWidth() / 2f;
        float y = clampY(getTranslationY());
        animate().translationX(right ? parentWidth() - getWidth() : 0).translationY(y).setDuration(120).start();
        prefs.setPosition(right, parentHeight() <= 0 ? 0 : y / parentHeight());
        dragging = false;
    }

    /** Re-applies the saved edge/height; also after size changes (rotation, new text width). */
    void restorePosition() {
        if (getParent() == null || parentWidth() == 0) return;
        setTranslationX(prefs.onRightEdge() ? parentWidth() - getWidth() : 0);
        setTranslationY(clampY(prefs.yFraction() * parentHeight()));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (!dragging) post(this::restorePosition);
    }
}
