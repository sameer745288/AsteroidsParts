/*
 * SPDX-License-Identifier: Apache-2.0
 */

package dev.sam.assistkey;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.StatusBarManager;
import android.app.SearchManager;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.service.notification.ZenModeConfig;
import android.service.quickaccesswallet.QuickAccessWalletService;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.WindowManagerGlobal;

import com.android.internal.app.AssistUtils;
import com.android.internal.policy.IKeyguardDismissCallback;
import com.android.internal.util.ScreenshotHelper;

import dev.sam.asteroidsparts.assist.IAssistKeyActions;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The few system actions an Assist Key press may run. One instance belongs to one connection
 * and one user. Calls arrive on Binder threads and never touch the input path.
 */
final class AssistKeyActions extends IAssistKeyActions.Stub {
    private static final String TAG = "AsteroidsAssistKey";

    private final Context mContext;
    private final int mUser;
    private final int mAppUid;
    private final String mAppPackage;
    private final KeyPressGrant mGrant;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger mUnlockRequest = new AtomicInteger();
    private volatile boolean mOpen = true;

    AssistKeyActions(Context context, int user, int appUid, String appPackage, long validMs) {
        mContext = context;
        mUser = user;
        mAppUid = appUid;
        mAppPackage = appPackage;
        mGrant = new KeyPressGrant(validMs);
    }

    /** Called on the input thread for a physical release that Android did not cancel. */
    void onKeyReleased() {
        if (mOpen) mGrant.allow(SystemClock.uptimeMillis());
    }

    void close() {
        mOpen = false;
        mGrant.revoke();
    }

    @Override
    public int launchApp(String packageName, String className) {
        return run(true, () -> packageName == null || className == null ? RESULT_UNAVAILABLE
                : openAfterUnlock(() -> findApp(packageName, className)));
    }

    @Override
    public int perform(int action) {
        boolean opensLocked = action == ACTION_CAMERA || action == ACTION_WALLET;
        return run(opensLocked, () -> switch (action) {
            case ACTION_CAMERA -> openCamera();
            case ACTION_WALLET -> openAfterUnlock(this::findWallet);
            case ACTION_ASSISTANT -> openAssistant();
            case ACTION_SCREENSHOT -> takeScreenshot();
            case ACTION_HOME -> pressKey(KeyEvent.KEYCODE_HOME);
            case ACTION_BACK -> pressKey(KeyEvent.KEYCODE_BACK);
            case ACTION_RECENTS -> pressKey(KeyEvent.KEYCODE_APP_SWITCH);
            case ACTION_NOTIFICATIONS -> {
                mContext.getSystemService(StatusBarManager.class).expandNotificationsPanel();
                yield RESULT_ACCEPTED;
            }
            default -> RESULT_DENIED;
        });
    }

    @Override
    public int getSoundMode() {
        enforceCaller();
        long token = Binder.clearCallingIdentity();
        try {
            return mContext.getSystemService(AudioManager.class).getRingerModeInternal();
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override
    public int setSoundMode(int mode) {
        return run(false, () -> {
            if (mode != AudioManager.RINGER_MODE_NORMAL && mode != AudioManager.RINGER_MODE_VIBRATE
                    && mode != AudioManager.RINGER_MODE_SILENT) {
                return RESULT_DENIED;
            }
            AudioManager audio = mContext.getSystemService(AudioManager.class);
            if (audio.isVolumeFixed()) return RESULT_FIXED_VOLUME;
            if (audio.getRingerModeInternal() == mode) return RESULT_ALREADY_SET;
            // Leaving Silent would end a Do Not Disturb mode that mutes the ringer.
            NotificationManager notifications = mContext.getSystemService(NotificationManager.class);
            if (ZenModeConfig.isZenOverridingRinger(notifications.getZenMode(),
                    notifications.getConsolidatedNotificationPolicy())) {
                return RESULT_DO_NOT_DISTURB;
            }
            // The volume panel's route. The public one would also switch Do Not Disturb.
            audio.setRingerModeInternal(mode);
            return audio.getRingerModeInternal() == mode ? RESULT_ACCEPTED : RESULT_FAILED;
        });
    }

    private interface Request {
        int run();
    }

    /** Checks the caller, the key release and the device before doing one thing as the system. */
    private int run(boolean opensLocked, Request request) {
        enforceCaller();
        boolean granted = mGrant.take(SystemClock.uptimeMillis());
        if (!mOpen || !granted) return RESULT_STALE;
        long token = Binder.clearCallingIdentity();
        try {
            if (!isUserReady()) return RESULT_USER_UNAVAILABLE;
            if (!opensLocked) {
                if (!mContext.getSystemService(PowerManager.class).isInteractive()) {
                    return RESULT_DISPLAY_ASLEEP;
                }
                if (isLocked()) return RESULT_KEYGUARD;
            }
            return request.run();
        } catch (ActivityNotFoundException e) {
            return RESULT_UNAVAILABLE;
        } catch (SecurityException e) {
            Log.w(TAG, "Action denied", e);
            return RESULT_DENIED;
        } catch (RuntimeException e) {
            Log.e(TAG, "Action failed", e);
            return RESULT_FAILED;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private void enforceCaller() {
        if (Binder.getCallingUid() != mAppUid) {
            throw new SecurityException("Assist Key actions belong to AsteroidsParts");
        }
    }

    private boolean isUserReady() {
        return ActivityManager.getCurrentUser() == mUser
                && mContext.getSystemService(UserManager.class).isUserUnlocked(user())
                && Settings.Secure.getIntForUser(mContext.getContentResolver(),
                        Settings.Secure.USER_SETUP_COMPLETE, 0, mUser) != 0;
    }

    private boolean isLocked() {
        KeyguardManager keyguard = mContext.getSystemService(KeyguardManager.class);
        return keyguard.isKeyguardLocked() || keyguard.isDeviceLocked(mUser);
    }

    private UserHandle user() {
        return UserHandle.of(mUser);
    }

    private List<ResolveInfo> activities(Intent intent) {
        return mContext.getPackageManager().queryIntentActivitiesAsUser(intent,
                PackageManager.MATCH_DIRECT_BOOT_AWARE | PackageManager.MATCH_DIRECT_BOOT_UNAWARE,
                mUser);
    }

    private interface Target {
        /** Null when nothing can be opened now. */
        Intent find();
    }

    /** Apps open only behind the phone's own lock screen: PIN, pattern, password or biometrics. */
    private int openAfterUnlock(Target target) {
        Intent intent = target.find();
        if (intent == null) return RESULT_UNAVAILABLE;
        wake(PowerManager.WAKE_REASON_APPLICATION);
        if (!isLocked()) {
            startActivity(intent);
            return RESULT_ACCEPTED;
        }
        // A newer press replaces an app that still waits for the unlock.
        int request = mUnlockRequest.incrementAndGet();
        try {
            WindowManagerGlobal.getWindowManagerService().dismissKeyguard(
                    new IKeyguardDismissCallback.Stub() {
                        @Override
                        public void onDismissSucceeded() {
                            mHandler.post(() -> openUnlocked(request, target));
                        }

                        @Override
                        public void onDismissError() {
                            Log.i(TAG, "The lock screen did not open");
                        }

                        @Override
                        public void onDismissCancelled() {
                            mUnlockRequest.compareAndSet(request, request + 1);
                        }
                    }, null);
        } catch (RemoteException e) {
            throw e.rethrowFromSystemServer();
        }
        return RESULT_ACCEPTED;
    }

    /** Runs after SystemUI reports a successful unlock, which can take the user a while. */
    private void openUnlocked(int request, Target target) {
        if (!mOpen || !mUnlockRequest.compareAndSet(request, request + 1) || !isUserReady()) return;
        try {
            // The app may have changed since the key press.
            Intent intent = target.find();
            if (intent != null) startActivity(intent);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot open the app after unlocking", e);
        }
    }

    /** Over a lock screen this uses Android's secure camera, which hides the user's photos. */
    private int openCamera() {
        boolean locked = isLocked();
        Intent intent = new Intent(locked ? MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                : MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        if (activities(intent).isEmpty()) return RESULT_UNAVAILABLE;
        wake(PowerManager.WAKE_REASON_CAMERA_LAUNCH);
        startActivity(intent);
        return RESULT_ACCEPTED;
    }

    private void wake(int reason) {
        PowerManager power = mContext.getSystemService(PowerManager.class);
        if (!power.isInteractive()) power.wakeUp(SystemClock.uptimeMillis(), reason, TAG);
    }

    private void startActivity(Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        mContext.startActivityAsUser(intent, user());
        // Otherwise an open notification shade would keep covering the new activity.
        mContext.getSystemService(StatusBarManager.class).collapsePanels();
    }

    private Intent findApp(String packageName, String className) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(packageName);
        // The stored component may be gone, disabled or renamed since it was chosen.
        for (ResolveInfo entry : activities(intent)) {
            ActivityInfo activity = entry.activityInfo;
            if (activity.packageName.equals(packageName) && activity.name.equals(className)) {
                return explicit(intent, activity);
            }
        }
        return null;
    }

    /** The wallet view of the default wallet app, or that app's launcher entry. */
    private Intent findWallet() {
        List<String> wallets = mContext.getSystemService(RoleManager.class)
                .getRoleHoldersAsUser(RoleManager.ROLE_WALLET, user());
        if (wallets.isEmpty()) return null;
        String wallet = wallets.get(0);
        for (Intent intent : new Intent[] {
                new Intent(QuickAccessWalletService.ACTION_VIEW_WALLET).setPackage(wallet),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(wallet)}) {
            for (ResolveInfo entry : activities(intent)) {
                Intent found = explicit(intent, entry.activityInfo);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Never starts as the system what AsteroidsParts itself would not be allowed to start. */
    private Intent explicit(Intent intent, ActivityInfo activity) {
        if (!activity.exported || (activity.permission != null
                && mContext.getPackageManager().checkPermission(activity.permission, mAppPackage)
                        != PackageManager.PERMISSION_GRANTED)) {
            return null;
        }
        return new Intent(intent).setPackage(null)
                .setComponent(new ComponentName(activity.packageName, activity.name));
    }

    private int openAssistant() {
        if (new AssistUtils(mContext).getAssistComponentForUser(mUser) == null) {
            return RESULT_UNAVAILABLE;
        }
        Bundle args = new Bundle();
        args.putLong(Intent.EXTRA_TIME, SystemClock.uptimeMillis());
        args.putInt(AssistUtils.INVOCATION_TYPE_KEY, AssistUtils.INVOCATION_TYPE_ASSIST_BUTTON);
        mContext.getSystemService(SearchManager.class).launchAssist(args);
        return RESULT_ACCEPTED;
    }

    private int takeScreenshot() {
        new ScreenshotHelper(mContext).takeScreenshot(
                WindowManager.ScreenshotSource.SCREENSHOT_KEY_OTHER,
                mHandler, null);
        return RESULT_ACCEPTED;
    }

    /** Android's own navigation route. The virtual keyboard ID keeps it away from our handler. */
    private int pressKey(int code) {
        long now = SystemClock.uptimeMillis();
        InputManager input = mContext.getSystemService(InputManager.class);
        boolean down = input.injectInputEvent(key(now, KeyEvent.ACTION_DOWN, code),
                InputManager.INJECT_INPUT_EVENT_MODE_ASYNC);
        boolean up = input.injectInputEvent(key(now, KeyEvent.ACTION_UP, code),
                InputManager.INJECT_INPUT_EVENT_MODE_ASYNC);
        return down && up ? RESULT_ACCEPTED : RESULT_FAILED;
    }

    private static KeyEvent key(long time, int action, int code) {
        return new KeyEvent(time, time, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD);
    }
}
