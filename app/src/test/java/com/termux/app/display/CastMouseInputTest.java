package com.termux.app.display;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class CastMouseInputTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final View surface = new View(context);
    private final CastMouseInput input = new CastMouseInput();
    private final TouchpadGesture touchpad = new TouchpadGesture(null);
    private TerminalPresentation presentation;

    @After
    public void dismissPresentation() {
        if (presentation != null) presentation.dismiss();
    }

    @Test
    public void consumesTouchUpAfterGenericButtonReleaseOutsideTerminal() {
        showPresentation();
        assertTrue(dispatch(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY, 50));
        assertTrue(dispatch(MotionEvent.ACTION_MOVE, MotionEvent.BUTTON_PRIMARY, 150));
        assertTrue(dispatch(MotionEvent.ACTION_BUTTON_RELEASE, 0, 150));
        assertTrue(dispatch(MotionEvent.ACTION_UP, 0, 150));
    }

    @Test
    public void leavesMouseGestureThatStartedOnPhoneControlsWithThoseControls() {
        showPresentation();
        assertFalse(dispatch(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY, 150));
        assertFalse(dispatch(MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.BUTTON_PRIMARY, 50));
        assertFalse(dispatch(MotionEvent.ACTION_MOVE, MotionEvent.BUTTON_PRIMARY, 50));
        assertFalse(dispatch(MotionEvent.ACTION_UP, 0, 50));
    }

    @Test
    public void releasingAfterSurfaceLosesLayoutClearsTheMouseStream() {
        showPresentation();
        assertTrue(dispatch(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY, 50));
        assertTrue(dispatch(MotionEvent.ACTION_MOVE, MotionEvent.BUTTON_PRIMARY, 75));
        surface.layout(0, 0, 0, 0);
        assertTrue(dispatch(MotionEvent.ACTION_UP, 0, 75));

        surface.layout(0, 0, 100, 100);
        assertFalse(dispatch(MotionEvent.ACTION_MOVE, MotionEvent.BUTTON_PRIMARY, 75));
        assertTrue(dispatch(MotionEvent.ACTION_HOVER_MOVE, 0, 75));
    }

    @Test
    public void disconnectDuringDragClearsGestureAndAllowsNextMouseMovement() {
        showPresentation();
        assertTrue(dispatch(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY, 50));
        assertTrue(dispatch(MotionEvent.ACTION_MOVE, MotionEvent.BUTTON_PRIMARY, 75));
        input.onDeviceRemoved(1, presentation);
        assertFalse(dispatch(MotionEvent.ACTION_UP, 0, 75));
        assertTrue(dispatch(MotionEvent.ACTION_HOVER_MOVE, 0, 75));
    }

    private void showPresentation() {
        Display display = context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        presentation = new TerminalPresentation(context, display, null, null, 14, null);
        presentation.show();
        View content = presentation.findViewById(android.R.id.content);
        int size = View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY);
        content.measure(size, size);
        content.layout(0, 0, 200, 200);
        surface.layout(0, 0, 100, 100);
    }

    private boolean dispatch(int action, int buttons, float x) {
        MotionEvent.PointerProperties pointer = new MotionEvent.PointerProperties();
        pointer.id = 0;
        pointer.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords coordinates = new MotionEvent.PointerCoords();
        coordinates.x = x;
        coordinates.y = 50;
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1,
            new MotionEvent.PointerProperties[]{pointer}, new MotionEvent.PointerCoords[]{coordinates},
            0, buttons, 1, 1, 1, 0, InputDevice.SOURCE_MOUSE, 0);
        try {
            return input.dispatch(event, surface, presentation, touchpad);
        } finally {
            event.recycle();
        }
    }
}
