package com.termux.app.lock;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import com.termux.R;
import com.termux.app.crash.CrashReporter;

/**
 * Optional fingerprint/device-credential lock. Only covers the UI with an opaque view;
 * the TermuxService and its sessions keep running while locked.
 */
public final class AppLock {
    private static final String PREFS = "app_lock";
    private static final String TIMEOUT = "timeout_minutes";
    private static final int AUTHENTICATORS_30 = BiometricManager.Authenticators.BIOMETRIC_WEAK
        | BiometricManager.Authenticators.DEVICE_CREDENTIAL;

    private final FragmentActivity activity;
    private final Runnable onLock;
    private final Runnable onUnlock;
    private View cover;
    private long hiddenAt;
    private boolean unlockedOnce;
    private boolean prompting;

    public AppLock(FragmentActivity activity, Runnable onLock) {
        this(activity, onLock, () -> {});
    }

    public AppLock(FragmentActivity activity, Runnable onLock, Runnable onUnlock) {
        this.activity = activity;
        this.onUnlock = onUnlock;
        this.onLock = onLock;
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public int timeoutMinutes() {
        return prefs().getInt(TIMEOUT, -1);
    }

    public boolean isLocked() {
        return cover != null;
    }

    public void onStop() {
        if (cover == null) hiddenAt = SystemClock.elapsedRealtime();
    }

    public void onResume() {
        if (cover != null) { prompt(); return; }
        if (!AppLockPolicy.shouldLock(timeoutMinutes(), hiddenAt, SystemClock.elapsedRealtime(), unlockedOnce)) return;
        if (!canAuthenticate()) return; // never lock the user out when no credential is enrolled
        showCover();
        prompt();
    }

    private boolean canAuthenticate() {
        BiometricManager manager = BiometricManager.from(activity);
        int result = Build.VERSION.SDK_INT >= 30 ? manager.canAuthenticate(AUTHENTICATORS_30)
            : manager.canAuthenticate();
        if (result == BiometricManager.BIOMETRIC_SUCCESS) return true;
        // Below API 30 device credential fallback works even without enrolled biometrics.
        android.app.KeyguardManager km = (android.app.KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
        return Build.VERSION.SDK_INT < 30 && km != null
            && (Build.VERSION.SDK_INT >= 23 ? km.isDeviceSecure() : km.isKeyguardSecure());
    }

    private void showCover() {
        onLock.run();

        FrameLayout layout = new FrameLayout(activity);
        layout.setBackgroundColor(Color.parseColor("#1e1e2e"));
        layout.setClickable(true);
        TextView text = new TextView(activity);
        text.setText(R.string.app_lock_locked);
        text.setTextColor(ContextCompat.getColor(activity, R.color.terminal_home_text));
        text.setTextSize(16);
        text.setPadding(48, 48, 48, 48);
        text.setOnClickListener(v -> prompt());
        layout.addView(text, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        activity.addContentView(layout, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        cover = layout;
    }

    private void unlock() {
        unlockedOnce = true;
        hiddenAt = 0;
        if (cover != null && cover.getParent() instanceof ViewGroup) ((ViewGroup) cover.getParent()).removeView(cover);
        cover = null;
        onUnlock.run();
    }

    @SuppressWarnings("deprecation")
    private void prompt() {
        if (prompting || activity.isFinishing() || activity.isDestroyed()
            || activity.getSupportFragmentManager().isStateSaved()) return;
        CrashReporter.action("Authenticate app lock");
        BiometricPrompt.PromptInfo.Builder info = new BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.app_lock_title));
        if (Build.VERSION.SDK_INT >= 30) info.setAllowedAuthenticators(AUTHENTICATORS_30);
        else info.setDeviceCredentialAllowed(true);
        BiometricPrompt prompt = new BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult r) {
                    prompting = false; unlock();
                }
                @Override public void onAuthenticationError(int code, @NonNull CharSequence msg) {
                    prompting = false; // stay covered; tap the text to retry
                }
            });
        prompting = true;
        prompt.authenticate(info.build());
    }

    /** Settings dialog: Off / Immediately / 1 / 5 / 15 minutes. */
    public void configure() {
        String[] labels = activity.getResources().getStringArray(R.array.app_lock_timeouts);
        new AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.app_lock_title)
            .setSingleChoiceItems(labels, AppLockPolicy.indexOf(timeoutMinutes()), (d, which) -> {
                prefs().edit().putInt(TIMEOUT, AppLockPolicy.TIMEOUTS[which]).apply();
                unlockedOnce = true; // enabling must not lock the current visible session
                d.dismiss();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }
}
