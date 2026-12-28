package local.signalisport.launcher;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

/** Which button of ControlSettings a gamepad event is. Android gives the same codes for all gamepads it knows. */
final class PadButtons {
    static int key(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A: return 4;
            case KeyEvent.KEYCODE_BUTTON_B: return 5;
            case KeyEvent.KEYCODE_BUTTON_X: return 7;
            case KeyEvent.KEYCODE_BUTTON_Y: return 8;
            case KeyEvent.KEYCODE_BUTTON_L1: return 10;
            case KeyEvent.KEYCODE_BUTTON_L2: return 11;
            case KeyEvent.KEYCODE_BUTTON_R1: return 12;
            case KeyEvent.KEYCODE_BUTTON_R2: return 13;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return 14;
            case KeyEvent.KEYCODE_BUTTON_START: return 15;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return 17;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return 18;
            case KeyEvent.KEYCODE_DPAD_UP: return 19;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return 20;
            case KeyEvent.KEYCODE_DPAD_DOWN: return 21;
            case KeyEvent.KEYCODE_DPAD_LEFT: return 22;
            default: return -1;
        }
    }

    /** Triggers and the cross are axes on many gamepads. The sticks cannot be chosen. */
    static int motion(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || e.getActionMasked() != MotionEvent.ACTION_MOVE) return -1;
        if (Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)) > .6f) return 11;
        if (Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)) > .6f) return 13;
        float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        return y < -.6f ? 19 : x > .6f ? 20 : y > .6f ? 21 : x < -.6f ? 22 : -1;
    }

    private PadButtons() { }
}
