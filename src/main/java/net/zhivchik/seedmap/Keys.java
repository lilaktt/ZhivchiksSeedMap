package net.zhivchik.seedmap;

import com.mojang.blaze3d.platform.InputConstants;

public final class Keys {
    public static final int MOUSE_LEFT = InputConstants.MOUSE_BUTTON_LEFT;
    public static final int MOUSE_RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    public static final int MOUSE_MIDDLE = InputConstants.MOUSE_BUTTON_MIDDLE;
    public static final int ESCAPE = InputConstants.KEY_ESCAPE;
    public static final int ENTER = InputConstants.KEY_RETURN;
    public static final int KP_ENTER = InputConstants.KEY_NUMPADENTER;
    public static final int EQUAL = InputConstants.KEY_EQUALS;
    public static final int KP_ADD = InputConstants.KEY_ADD;
    public static final int MINUS = InputConstants.KEY_MINUS;
//#if MC >= 26.3
    public static final int KP_SUBTRACT = 86;
//#else
    public static final int KP_SUBTRACT = 333;
//#endif
    public static final int SPACE = InputConstants.KEY_SPACE;
    public static final int LEFT = InputConstants.KEY_LEFT;
    public static final int RIGHT = InputConstants.KEY_RIGHT;
    public static final int UP = InputConstants.KEY_UP;
    public static final int DOWN = InputConstants.KEY_DOWN;
    public static final int N = InputConstants.KEY_N;
    public static final int M = InputConstants.KEY_M;
    public static final int UNKNOWN = InputConstants.UNKNOWN.getValue();
//#if MC >= 26.3
    public static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYBOARD;
//#else
    public static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYSYM;
//#endif

    private Keys() {}
}
