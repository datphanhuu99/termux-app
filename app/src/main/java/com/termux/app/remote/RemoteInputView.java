package com.termux.app.remote;

import android.content.Context;
import android.util.SparseArray;
import android.util.SparseBooleanArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;

final class RemoteInputView extends SurfaceView {
    private final SparseArray<RemoteCoordinates.Position> fingers = new SparseArray<>();
    private final SparseBooleanArray pressedKeys = new SparseBooleanArray();
    private RemoteCoordinates.Position mousePosition;
    private int mouseButtons;
    private int videoWidth;
    private int videoHeight;
    private ScrcpyControlChannel control;

    RemoteInputView(Context context) {
        super(context);
        setFocusableInTouchMode(true);
    }

    void setControl(ScrcpyControlChannel channel) {
        releaseInput();
        control = channel;
    }

    void setVideoSize(int width, int height) {
        if (videoWidth == width && videoHeight == height) return;
        videoWidth = width;
        videoHeight = height;
        releasePointers();
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        if (videoWidth > 0 && videoHeight > 0) {
            if ((long) width * videoHeight > (long) height * videoWidth) {
                width = Math.round((float) height * videoWidth / videoHeight);
            } else {
                height = Math.round((float) width * videoHeight / videoWidth);
            }
        }
        setMeasuredDimension(width, height);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (control == null) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) requestFocus();
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return handleMouse(event);
        if (mouseButtons != 0) return false;
        if (action == MotionEvent.ACTION_CANCEL) {
            releasePointers();
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < event.getPointerCount(); i++) {
                sendFinger(event, i, MotionEvent.ACTION_MOVE);
            }
        } else if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            sendFinger(event, event.getActionIndex(), MotionEvent.ACTION_DOWN);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            sendFinger(event, event.getActionIndex(), MotionEvent.ACTION_UP);
        }
        return true;
    }

    private void sendFinger(MotionEvent event, int index, int action) {
        int id = event.getPointerId(index);
        boolean down = action == MotionEvent.ACTION_DOWN;
        if (!down && fingers.get(id) == null) return;
        RemoteCoordinates.Position position = position(event, index, !down);
        if (position == null) {
            if (down) return;
            position = fingers.get(id);
        }
        boolean up = action == MotionEvent.ACTION_UP;
        if (send(ScrcpyControl.touch(action, id, position, up ? 0 : event.getPressure(index), 0, 0))) {
            if (up) fingers.remove(id);
            else fingers.put(id, position);
        }
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (control != null && event.isFromSource(InputDevice.SOURCE_MOUSE) && handleMouse(event)) return true;
        return super.onGenericMotionEvent(event);
    }

    private boolean handleMouse(MotionEvent event) {
        if (fingers.size() != 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL) {
            releasePointers();
            return true;
        }
        RemoteCoordinates.Position position = position(event, 0, mouseButtons != 0);
        if (position == null) return false;
        switch (action) {
            case MotionEvent.ACTION_SCROLL:
                return send(ScrcpyControl.scroll(position, event.getAxisValue(MotionEvent.AXIS_HSCROLL),
                    event.getAxisValue(MotionEvent.AXIS_VSCROLL), event.getButtonState()));
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_BUTTON_PRESS:
            case MotionEvent.ACTION_BUTTON_RELEASE:
                requestFocus();
                updateMouseButtons(position, event.getButtonState());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mouseButtons == 0) return false;
                mousePosition = position;
                return send(ScrcpyControl.touch(action, ScrcpyControl.MOUSE, position, 1, 0, mouseButtons));
            case MotionEvent.ACTION_HOVER_MOVE:
                return mouseButtons == 0 && send(ScrcpyControl.touch(action, ScrcpyControl.MOUSE, position, 0, 0, 0));
            default:
                return false;
        }
    }

    private void updateMouseButtons(RemoteCoordinates.Position position, int buttons) {
        mousePosition = position;
        // Android may report the same transition in both touch and generic motion events.
        int changed = mouseButtons ^ buttons;
        while (changed != 0) {
            int button = Integer.lowestOneBit(changed);
            changed ^= button;
            mouseButtons ^= button;
            boolean down = (buttons & button) != 0;
            send(ScrcpyControl.touch(down ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP,
                ScrcpyControl.MOUSE, position, mouseButtons == 0 ? 0 : 1, button, mouseButtons));
        }
    }

    boolean forwardKey(KeyEvent event) {
        if (!hasFocus() || control == null || !event.isFromSource(InputDevice.SOURCE_KEYBOARD)) return false;
        int key = event.getKeyCode();
        int action = event.getAction();
        if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_UNKNOWN) return false;
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        if ((action == KeyEvent.ACTION_UP || event.getRepeatCount() > 0) && !pressedKeys.get(key)) return false;
        if (!send(ScrcpyControl.key(action, key, event.getRepeatCount(), event.getMetaState()))) return false;
        if (action == KeyEvent.ACTION_DOWN) pressedKeys.put(key, true);
        else pressedKeys.delete(key);
        return true;
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previous) {
        super.onFocusChanged(gainFocus, direction, previous);
        if (!gainFocus) releaseInput();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) releaseInput();
    }

    private void releaseInput() {
        releasePointers();
        for (int i = 0; i < pressedKeys.size(); i++) {
            send(ScrcpyControl.key(KeyEvent.ACTION_UP, pressedKeys.keyAt(i), 0, 0));
        }
        pressedKeys.clear();
    }

    private void releasePointers() {
        for (int i = 0; i < fingers.size(); i++) {
            send(ScrcpyControl.touch(MotionEvent.ACTION_UP, fingers.keyAt(i),
                resize(fingers.valueAt(i)), 0, 0, 0));
        }
        fingers.clear();
        if (mouseButtons != 0) updateMouseButtons(resize(mousePosition), 0);
        mousePosition = null;
    }

    private RemoteCoordinates.Position resize(RemoteCoordinates.Position position) {
        return RemoteCoordinates.map(position.x, position.y, position.width, position.height,
            videoWidth, videoHeight, true);
    }

    private RemoteCoordinates.Position position(MotionEvent event, int index, boolean clamp) {
        return RemoteCoordinates.map(event.getX(index), event.getY(index),
            getWidth(), getHeight(), videoWidth, videoHeight, clamp);
    }

    boolean send(byte[] message) {
        return control != null && control.send(message);
    }
}
