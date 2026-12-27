package com.zodi0x.openlara;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Locale;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnGenericMotionListener;
import android.view.View.OnKeyListener;
import android.view.View.OnTouchListener;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

public class MainActivity extends Activity implements OnTouchListener, OnKeyListener, OnGenericMotionListener, InputManager.InputDeviceListener {
    static final int MAX_JOYSTICKS = 4;

    private GLSurfaceView glSurfaceView;
    private Wrapper wrapper;
    private InputManager inputManager;
    private final int[] joyDeviceIds = { -1, -1, -1, -1 };
    private final float[] lastVibe = { 0f, 0f, 0f, 0f };

    private void applyImmersiveMode() {
        Window window = getWindow();
        if (window == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private void configureDisplay() {
        Window window = getWindow();
        if (window == null) return;

        // Keep the screen awake during cutscenes and controller play.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        WindowManager.LayoutParams params = window.getAttributes();

        // Render edge-to-edge into display cutouts (notches / punch-holes).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        // Prefer the highest supported refresh rate at the current resolution (90/120 Hz phones).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display display = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    ? getDisplay()
                    : window.getWindowManager().getDefaultDisplay();
            if (display != null) {
                Display.Mode current = display.getMode();
                Display.Mode best = current;
                for (Display.Mode mode : display.getSupportedModes()) {
                    if (mode.getPhysicalWidth() == current.getPhysicalWidth()
                            && mode.getPhysicalHeight() == current.getPhysicalHeight()
                            && mode.getRefreshRate() > best.getRefreshRate()) {
                        best = mode;
                    }
                }
                params.preferredDisplayModeId = best.getModeId();
            }
        }

        window.setAttributes(params);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersiveMode();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!GameFiles.hasStoragePermission(this)
                || !GameFiles.scan(GameFiles.getGameDir()).hasAnyGame()) {
            startActivity(new Intent(this, SetupActivity.class));
            finish();
            return;
        }

        configureDisplay();

        GLSurfaceView view = new GLSurfaceView(this);
        view.setEGLContextClientVersion(3);
        view.setEGLConfigChooser(8, 8, 8, 8, 16, 8);
        view.setPreserveEGLContextOnPause(true);
        view.setRenderer(wrapper = new Wrapper(this));

        view.setFocusable(true);
        view.setFocusableInTouchMode(true);

        view.setOnTouchListener(this);
        view.setOnGenericMotionListener(this);
        view.setOnKeyListener(this);

        setContentView(view);
        applyImmersiveMode();

        glSurfaceView = view;

        inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        if (inputManager != null) {
            syncConnectedControllers();
            inputManager.registerInputDeviceListener(this, null);
        }

        try {
            GameFiles.ensureGameDir();
            String contentDir = getIntent().getStringExtra(GameFiles.EXTRA_CONTENT_DIR);
            String levelFile = getIntent().getStringExtra(GameFiles.EXTRA_LEVEL_FILE);
            boolean useEasyStart = getIntent().getBooleanExtra(GameFiles.EXTRA_USE_EASY_START, true);
            if (levelFile == null || levelFile.isEmpty() || contentDir == null || contentDir.isEmpty()) {
                GameFiles.GameEntry entry = GameFiles.getSelectedGame(this, GameFiles.scan(GameFiles.getGameDir()));
                if (entry != null) {
                    contentDir = entry.contentDir;
                    levelFile = entry.levelFile;
                    useEasyStart = entry.useEasyStart;
                }
            }
            String resolvedContentDir = GameFiles.getGameDirPathWithSlash();
            if (contentDir != null && !contentDir.isEmpty()) {
                java.io.File candidate = new java.io.File(contentDir);
                if (candidate.isDirectory() && GameFiles.isInsideGameDir(candidate)) {
                    resolvedContentDir = GameFiles.withTrailingSlash(candidate.getAbsolutePath());
                }
            }
            wrapper.onCreate(
                    resolvedContentDir,
                    getCacheDir().getAbsolutePath() + "/",
                    levelFile,
                    useEasyStart);
        } catch (Exception e) {
            e.printStackTrace();
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        stopAllVibration();
        if (inputManager != null) {
            inputManager.unregisterInputDeviceListener(this);
            inputManager = null;
        }
        if (wrapper != null) {
            wrapper.onDestroy();
        }
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        stopAllVibration();
        if (wrapper != null) {
            wrapper.onPause();
        }
        if (glSurfaceView != null) {
            glSurfaceView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (inputManager != null) {
            syncConnectedControllers();
        }
        if (glSurfaceView != null) {
            glSurfaceView.onResume();
        }
        if (wrapper != null) {
            wrapper.onResume();
        }
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        int action = event.getAction();
        int type = action & MotionEvent.ACTION_MASK;
        int state;

        switch (type) {
            case MotionEvent.ACTION_DOWN :
            case MotionEvent.ACTION_UP :
            case MotionEvent.ACTION_MOVE :
                state = type == MotionEvent.ACTION_MOVE ? 3 : (type == MotionEvent.ACTION_DOWN ? 2 : 1);
                for (int i = 0; i < event.getPointerCount(); i++)
                    wrapper.onTouch(event.getPointerId(i), state, event.getX(i), event.getY(i));
                break;
            case MotionEvent.ACTION_POINTER_DOWN :
            case MotionEvent.ACTION_POINTER_UP :
                int i = (action & MotionEvent.ACTION_POINTER_INDEX_MASK) >> MotionEvent.ACTION_POINTER_INDEX_SHIFT;
                state = type == MotionEvent.ACTION_POINTER_DOWN ? 2 : 1;
                wrapper.onTouch(event.getPointerId(i), state, event.getX(i), event.getY(i));
                break;
            case MotionEvent.ACTION_CANCEL :
                // Release every active pointer so system gestures never leave buttons stuck.
                for (int p = 0; p < event.getPointerCount(); p++)
                    wrapper.onTouch(event.getPointerId(p), 1, event.getX(p), event.getY(p));
                wrapper.requestCancelTouches();
                break;
        }
        return true;
    }

    boolean isGamepad(int src) {
        return (src & (InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)) != 0;
    }

    private boolean isControllerDevice(InputDevice device) {
        if (device == null || device.isVirtual()) return false;
        int src = device.getSources();
        return isGamepad(src);
    }

    private void syncConnectedControllers() {
        for (int deviceId : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(deviceId);
            if (isControllerDevice(device)) {
                assignJoySlot(deviceId);
            }
        }
    }

    private int assignJoySlot(int deviceId) {
        synchronized (joyDeviceIds) {
            for (int i = 0; i < MAX_JOYSTICKS; i++) {
                if (joyDeviceIds[i] == deviceId) return i;
            }
            for (int i = 0; i < MAX_JOYSTICKS; i++) {
                if (joyDeviceIds[i] == -1) {
                    joyDeviceIds[i] = deviceId;
                    if (wrapper != null) wrapper.setJoyConnected(i, true);
                    return i;
                }
            }
            return -1;
        }
    }

    int getJoyIndex(int deviceId) {
        return assignJoySlot(deviceId);
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        InputDevice device = InputDevice.getDevice(deviceId);
        if (isControllerDevice(device)) {
            assignJoySlot(deviceId);
        }
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        int slot = -1;
        synchronized (joyDeviceIds) {
            for (int i = 0; i < MAX_JOYSTICKS; i++) {
                if (joyDeviceIds[i] == deviceId) {
                    joyDeviceIds[i] = -1;
                    slot = i;
                    break;
                }
            }
        }
        if (slot != -1) {
            lastVibe[slot] = 0f;
            if (wrapper != null) wrapper.setJoyConnected(slot, false);
        }
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
        // No-op
    }

    private Vibrator getVibratorForSlot(int index) {
        int deviceId = -1;
        synchronized (joyDeviceIds) {
            if (index >= 0 && index < MAX_JOYSTICKS) {
                deviceId = joyDeviceIds[index];
            }
        }
        if (deviceId != -1) {
            InputDevice device = InputDevice.getDevice(deviceId);
            if (device != null) {
                Vibrator devVib;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    VibratorManager vm = device.getVibratorManager();
                    devVib = vm != null ? vm.getDefaultVibrator() : null;
                } else {
                    devVib = device.getVibrator();
                }
                if (devVib != null && devVib.hasVibrator()) {
                    return devVib;
                }
            }
        }
        // Fallback to phone haptic motor only for player 1.
        if (index == 0) {
            Vibrator sysVib;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                sysVib = vm != null ? vm.getDefaultVibrator() : null;
            } else {
                sysVib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (sysVib != null && sysVib.hasVibrator()) {
                return sysVib;
            }
        }
        return null;
    }

    void vibrateController(int index, float left, float right) {
        if (index < 0 || index >= MAX_JOYSTICKS) return;
        float intensity = Math.max(0f, Math.min(1f, Math.max(left, right)));
        if (Math.abs(intensity - lastVibe[index]) < 0.05f && (intensity <= 0.01f) == (lastVibe[index] <= 0.01f)) {
            return;
        }
        lastVibe[index] = intensity;

        try {
            Vibrator vib = getVibratorForSlot(index);
            if (vib == null) return;
            if (intensity <= 0.01f) {
                vib.cancel();
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int amp = Math.max(1, Math.min(255, Math.round(intensity * 255f)));
                vib.vibrate(VibrationEffect.createOneShot(120, amp));
            } else {
                vib.vibrate(120);
            }
        } catch (Exception ignored) {
            // Avoid crashing if a Bluetooth controller disconnects mid-rumble.
        }
    }

    private void stopAllVibration() {
        for (int i = 0; i < MAX_JOYSTICKS; i++) {
            lastVibe[i] = 0f;
            try {
                Vibrator vib = getVibratorForSlot(i);
                if (vib != null) vib.cancel();
            } catch (Exception ignored) {
            }
        }
    }

    private static boolean hasAxis(InputDevice device, int axis) {
        return device.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK) != null
                || device.getMotionRange(axis, InputDevice.SOURCE_GAMEPAD) != null;
    }

    @Override
    public boolean onGenericMotion(View v, MotionEvent event) {
        InputDevice device = event.getDevice();
        if (device == null) return false;
        int src = device.getSources();

        if (isGamepad(src)) {
            int index = getJoyIndex(event.getDeviceId());
            if (index < 0) return false;

            // sticks
            wrapper.onTouch(index, -3, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y));
            wrapper.onTouch(index, -4, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ));

            // analog triggers (L2 / R2) — handle Xbox, DualSense, and 8BitDo axis mappings
            if (hasAxis(device, MotionEvent.AXIS_LTRIGGER) || hasAxis(device, MotionEvent.AXIS_BRAKE)) {
                float lt = Math.max(
                        event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                        event.getAxisValue(MotionEvent.AXIS_BRAKE));
                wrapper.onTouch(index, -5, lt, 0);
            }
            if (hasAxis(device, MotionEvent.AXIS_RTRIGGER) || hasAxis(device, MotionEvent.AXIS_GAS)) {
                float rt = Math.max(
                        event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                        event.getAxisValue(MotionEvent.AXIS_GAS));
                wrapper.onTouch(index, -6, rt, 0);
            }

            // d-pad hat axes
            if ((src & InputDevice.SOURCE_DPAD) != InputDevice.SOURCE_DPAD) {
                float dx = event.getAxisValue(MotionEvent.AXIS_HAT_X);
                float dy = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
                wrapper.onTouch(index, dx >  0.5f ? -2 : -1, -14, 0);
                wrapper.onTouch(index, dy < -0.5f ? -2 : -1, -15, 0);
                wrapper.onTouch(index, dy >  0.5f ? -2 : -1, -16, 0);
                wrapper.onTouch(index, dx < -0.5f ? -2 : -1, -13, 0);
            }
        }

        return true;
    }

    @Override
    public boolean onKey(View v, int keyCode, KeyEvent event) {
        int action = event.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) {
            return false;
        }
        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() > 0) {
            return true;
        }

        int btn;

        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A      : btn = -1;  break;
            case KeyEvent.KEYCODE_BUTTON_B      : btn = -2;  break;
            case KeyEvent.KEYCODE_BUTTON_X      : btn = -3;  break;
            case KeyEvent.KEYCODE_BUTTON_Y      : btn = -4;  break;
            case KeyEvent.KEYCODE_BUTTON_L1     : btn = -5;  break;
            case KeyEvent.KEYCODE_BUTTON_R1     : btn = -6;  break;
            case KeyEvent.KEYCODE_BUTTON_SELECT : btn = -7;  break;
            case KeyEvent.KEYCODE_BUTTON_START  : btn = -8;  break;
            case KeyEvent.KEYCODE_BUTTON_THUMBL : btn = -9;  break;
            case KeyEvent.KEYCODE_BUTTON_THUMBR : btn = -10; break;
            case KeyEvent.KEYCODE_BUTTON_L2     : btn = -11; break;
            case KeyEvent.KEYCODE_BUTTON_R2     : btn = -12; break;
            case KeyEvent.KEYCODE_DPAD_LEFT     : btn = -13; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT    : btn = -14; break;
            case KeyEvent.KEYCODE_DPAD_UP       : btn = -15; break;
            case KeyEvent.KEYCODE_DPAD_DOWN     : btn = -16; break;
            case KeyEvent.KEYCODE_BACK          : btn = KeyEvent.KEYCODE_ESCAPE; break;
            case KeyEvent.KEYCODE_VOLUME_UP     :
            case KeyEvent.KEYCODE_VOLUME_DOWN   :
            case KeyEvent.KEYCODE_VOLUME_MUTE   : return false;
            default                             : btn = keyCode;
        }

        boolean isDown = action == KeyEvent.ACTION_DOWN;
        InputDevice device = event.getDevice();
        int index = 0;
        if (btn < 0 && device != null) {
            index = getJoyIndex(device.getId());
            if (index < 0) return false;
        }
        wrapper.onTouch(index, isDown ? -2 : -1, btn, 0);
        return true;
    }

    static {
        System.loadLibrary("game");
    }
}

class Touch {
    int id, state;
    float x, y;
    Touch(int _id, int _state, float _x, float _y) {
        id = _id;
        state = _state;
        x = _x;
        y = _y;
    }
}

class Wrapper implements GLSurfaceView.Renderer {
    public static native void nativeInit(String contentDir, String cacheDir, int langId, String levelFile, boolean useEasyStart);
    public static native void nativeFree();
    public static native void nativeReset();
    public static native void nativeResize(int x, int y, int w, int h);
    public static native void nativeUpdate();
    public static native void nativeFrameBegin();
    public static native void nativeFrameEnd();
    public static native void nativeFrameRender();
    public static native void nativeTouch(int id, int state, float x, float y);
    public static native void nativeJoyConnected(int index, boolean connected);
    public static native void nativeCancelTouches();
    public static native void nativeSoundState(boolean active);

    private final WeakReference<MainActivity> activityRef;
    volatile boolean ready = false;
    private String contentDir;
    private String cacheDir;
    private String levelFile;
    private boolean useEasyStart = true;
    private final ArrayList<Touch> touch = new ArrayList<>();
    private final boolean[] joyConnected = { false, false, false, false };
    private final boolean[] joyDirty = { false, false, false, false };
    private boolean cancelTouchesPending = false;

    Wrapper(MainActivity activity) {
        this.activityRef = new WeakReference<>(activity);
    }

    // Invoked from native osJoyVibrate()
    public void onVibrate(int index, float left, float right) {
        MainActivity activity = activityRef.get();
        if (activity != null) {
            activity.vibrateController(index, left, right);
        }
    }

    void onCreate(String contentDir, String cacheDir, String levelFile, boolean useEasyStart) {
        this.contentDir   = contentDir;
        this.cacheDir     = cacheDir;
        this.levelFile    = levelFile;
        this.useEasyStart = useEasyStart;
    }

    void onDestroy() {
        if (ready) {
            ready = false;
            nativeFree();
        }
    }

    void onPause() {
        synchronized (this) {
            touch.clear();
            cancelTouchesPending = true;
        }
        if (ready) {
            nativeSoundState(false);
        }
    }

    void onResume() {
        if (ready) {
            nativeSoundState(true);
            nativeReset();
        }
    }

    void onTouch(int id, int state, float x, float y) {
        synchronized (this) {
            touch.add(new Touch(id, state, x, y));
        }
    }

    void requestCancelTouches() {
        synchronized (this) {
            cancelTouchesPending = true;
        }
    }

    void setJoyConnected(int index, boolean connected) {
        if (index < 0 || index >= MainActivity.MAX_JOYSTICKS) return;
        synchronized (this) {
            joyConnected[index] = connected;
            joyDirty[index] = true;
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        nativeResize(0, 0, width, height);
    }

    int getLanguage() {
        String lang = Locale.getDefault().getLanguage();
        int id = 0;
        if (lang.startsWith("fr")) {
            id = 1;
        } else if (lang.startsWith("de")) {
            id = 2;
        } else if (lang.startsWith("es")) {
            id = 3;
        } else if (lang.startsWith("it")) {
            id = 4;
        } else if (lang.startsWith("pl")) {
            id = 5;
        } else if (lang.startsWith("pt")) {
            id = 6;
        } else if (lang.startsWith("ru") || lang.startsWith("be") || lang.startsWith("uk")) {
            id = 7;
        } else if (lang.startsWith("ja")) {
            id = 8;
        } else if (lang.startsWith("gr")) {
            id = 9;
        } else if (lang.startsWith("fi")) {
            id = 10;
        } else if (lang.startsWith("cs")) {
            id = 11;
        } else if (lang.startsWith("zh")) {
            id = 12;
        } else if (lang.startsWith("hu")) {
            id = 13;
        } else if (lang.startsWith("sv")) {
            id = 14;
        }
        return id;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        if (!ready) {
            synchronized (this) {
                for (int i = 0; i < MainActivity.MAX_JOYSTICKS; i++) {
                    nativeJoyConnected(i, joyConnected[i]);
                    joyDirty[i] = false;
                }
            }
            nativeInit(contentDir, cacheDir, getLanguage(), levelFile, useEasyStart);
            nativeSoundState(true);
            ready = true;
        }
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        synchronized (this) {
            for (int i = 0; i < MainActivity.MAX_JOYSTICKS; i++) {
                if (joyDirty[i]) {
                    nativeJoyConnected(i, joyConnected[i]);
                    joyDirty[i] = false;
                }
            }
            for (int i = 0; i < touch.size(); i++) {
                Touch t = touch.get(i);
                nativeTouch(t.id, t.state, t.x, t.y);
            }
            touch.clear();
            if (cancelTouchesPending) {
                nativeCancelTouches();
                cancelTouchesPending = false;
            }
        }

        nativeUpdate();
        nativeFrameBegin();
        nativeFrameRender();
        nativeFrameEnd();
    }
}
