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

import com.android.internal.app.AssistUtils;
import com.android.internal.util.ScreenshotHelper;

import dev.sam.asteroidsparts.assist.IAssistKeyActions;

import java.util.List;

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
        return run(() -> {
            if (packageName == null || className == null) return RESULT_UNAVAILABLE;
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(packageName);
            // The stored component may be gone, disabled or renamed since it was chosen.
            for (ResolveInfo entry : activities(intent)) {
                ActivityInfo activity = entry.activityInfo;
                if (activity.packageName.equals(packageName) && activity.name.equals(className)) {
                    return start(intent, activity);
                }
            }
            return RESULT_UNAVAILABLE;
        });
    }

    @Override
    public int perform(int action) {
        return run(() -> switch (action) {
            case ACTION_CAMERA -> startActivity(
                    new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
            case ACTION_WALLET -> openWallet();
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
        return run(() -> {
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
    private int run(Request request) {
        enforceCaller();
        boolean granted = mGrant.take(SystemClock.uptimeMillis());
        if (!mOpen || !granted) return RESULT_STALE;
        long token = Binder.clearCallingIdentity();
        try {
            int blocked = blocked();
            return blocked != RESULT_ACCEPTED ? blocked : request.run();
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

    private int blocked() {
        if (ActivityManager.getCurrentUser() != mUser
                || !mContext.getSystemService(UserManager.class).isUserUnlocked(user())
                || Settings.Secure.getIntForUser(mContext.getContentResolver(),
                        Settings.Secure.USER_SETUP_COMPLETE, 0, mUser) == 0) {
            return RESULT_USER_UNAVAILABLE;
        }
        if (!mContext.getSystemService(PowerManager.class).isInteractive()) {
            return RESULT_DISPLAY_ASLEEP;
        }
        KeyguardManager keyguard = mContext.getSystemService(KeyguardManager.class);
        return keyguard.isKeyguardLocked() || keyguard.isDeviceLocked(mUser)
                ? RESULT_KEYGUARD : RESULT_ACCEPTED;
    }

    private UserHandle user() {
        return UserHandle.of(mUser);
    }

    private List<ResolveInfo> activities(Intent intent) {
        return mContext.getPackageManager().queryIntentActivitiesAsUser(intent,
                PackageManager.MATCH_DIRECT_BOOT_AWARE | PackageManager.MATCH_DIRECT_BOOT_UNAWARE,
                mUser);
    }

    /** Never starts as the system what AsteroidsParts itself would not be allowed to start. */
    private int start(Intent intent, ActivityInfo activity) {
        if (!activity.exported || (activity.permission != null
                && mContext.getPackageManager().checkPermission(activity.permission, mAppPackage)
                        != PackageManager.PERMISSION_GRANTED)) {
            return RESULT_DENIED;
        }
        intent.setPackage(null);
        intent.setComponent(new ComponentName(activity.packageName, activity.name));
        return startActivity(intent);
    }

    private int startActivity(Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        mContext.startActivityAsUser(intent, user());
        // Otherwise an open notification shade would keep covering the new activity.
        mContext.getSystemService(StatusBarManager.class).collapsePanels();
        return RESULT_ACCEPTED;
    }

    /** The wallet view of the default wallet app, or that app's launcher entry. */
    private int openWallet() {
        List<String> wallets = mContext.getSystemService(RoleManager.class)
                .getRoleHoldersAsUser(RoleManager.ROLE_WALLET, user());
        if (wallets.isEmpty()) return RESULT_UNAVAILABLE;
        String wallet = wallets.get(0);
        for (Intent intent : new Intent[] {
                new Intent(QuickAccessWalletService.ACTION_VIEW_WALLET).setPackage(wallet),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(wallet)}) {
            for (ResolveInfo entry : activities(intent)) {
                if (start(new Intent(intent), entry.activityInfo) == RESULT_ACCEPTED) {
                    return RESULT_ACCEPTED;
                }
            }
        }
        return RESULT_UNAVAILABLE;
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
                new Handler(Looper.getMainLooper()), null);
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
