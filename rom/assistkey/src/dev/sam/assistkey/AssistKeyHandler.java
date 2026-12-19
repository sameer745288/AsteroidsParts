/*
 * SPDX-License-Identifier: Apache-2.0
 */

package dev.sam.assistkey;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Log;
import android.view.KeyEvent;

import com.android.internal.os.DeviceKeyHandler;

import dev.sam.asteroidsparts.assist.IAssistKeyInput;

/**
 * Forwards the A059 Assist Key to AsteroidsParts. Gestures, settings and choices stay in the app,
 * which can ask {@link AssistKeyActions} for the few actions only the system can run.
 *
 * Key events arrive on an input thread, so that path never blocks: one volatile read, a wake
 * lock and a oneway call. Binding state is confined to the main thread.
 *
 * The key always belongs to AsteroidsParts. With Assist Key turned off, or while the app is
 * unavailable, a press does nothing. It never falls through to the digital assistant.
 */
public final class AssistKeyHandler implements DeviceKeyHandler {
    private static final String TAG = "AsteroidsAssistKey";
    private static final String APP = "dev.sam.asteroidsparts";
    private static final ComponentName SERVICE = new ComponentName(APP,
            APP + ".features.assist.runtime.AssistKeyService");
    private static final int SCAN_CODE = 250;
    // Covers the double-press window, sensor read and flashlight callback after each event.
    private static final long WAKE_LOCK_MS = 2500;
    private static final long[] RETRY_MS = {1000, 5000, 30000};

    private final Context mContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final PowerManager.WakeLock mWakeLock;
    private final Runnable mRetry = this::reconcile;
    private final Runnable mRecover = this::recover;
    private volatile Session mSession;
    private Connection mBinding;
    private int mRetries;

    public AssistKeyHandler(Context context) {
        mContext = context;
        mWakeLock = context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG);
        mWakeLock.setReferenceCounted(false);

        IntentFilter users = new IntentFilter();
        users.addAction(Intent.ACTION_USER_UNLOCKED);
        users.addAction(Intent.ACTION_USER_SWITCHED);
        context.registerReceiverAsUser(mChanges, UserHandle.ALL, users, null, mHandler);

        IntentFilter packages = new IntentFilter();
        packages.addAction(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packages.addDataScheme("package");
        packages.addDataSchemeSpecificPart(APP, android.os.PatternMatcher.PATTERN_LITERAL);
        context.registerReceiverAsUser(mChanges, UserHandle.ALL, packages, null, mHandler);

        // Covers a handler that starts after the user is already unlocked.
        mHandler.post(mRetry);

        try {
            GlyphHost.start(context);
        } catch (RuntimeException e) {
            // Glyph must never take the Assist key down with it.
            Log.e(TAG, "Cannot start the Glyph host", e);
        }
    }

    @Override
    public KeyEvent handleKeyEvent(KeyEvent event) {
        // Injected events carry the virtual keyboard ID and follow the normal path.
        if (event.getScanCode() != SCAN_CODE || event.getKeyCode() != KeyEvent.KEYCODE_ASSIST
                || event.getDeviceId() <= 0) {
            return event;
        }
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        Session session = mSession;
        if (session == null) {
            if (down && event.getRepeatCount() == 0 && !mHandler.hasCallbacks(mRecover)) {
                mHandler.post(mRecover);
            }
        } else if (!down || event.getRepeatCount() == 0) {
            mWakeLock.acquire(WAKE_LOCK_MS);
            if (!down && !event.isCanceled()) session.actions.onKeyReleased();
            try {
                session.input.onKey(event.getDeviceId(), down, event.getDownTime(),
                        event.getEventTime(), event.isCanceled());
            } catch (RemoteException e) {
                Log.w(TAG, "Dropped key event", e);
            }
        }
        return null;
    }

    private final BroadcastReceiver mChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            boolean packageChanged = intent.getData() != null;
            if (packageChanged || (mBinding != null && mBinding.user != currentUser())) unbind();
            recover();
        }
    };

    /** Starts over after the retries ran out. This press is lost, the next one works. */
    private void recover() {
        mRetries = 0;
        reconcile();
    }

    private static int currentUser() {
        return ActivityManager.getCurrentUser();
    }

    private void reconcile() {
        mHandler.removeCallbacks(mRetry);
        if (mBinding != null) return;
        int user = currentUser();
        UserHandle handle = UserHandle.of(user);
        if (!mContext.getSystemService(UserManager.class).isUserUnlocked(handle)) return;
        int uid = systemAppUid(handle);
        if (uid < 0) return;

        Connection binding = new Connection(user, uid);
        mBinding = binding;
        boolean bound = false;
        try {
            bound = mContext.bindServiceAsUser(new Intent().setComponent(SERVICE), binding,
                    Context.BIND_AUTO_CREATE, handle);
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot bind AsteroidsParts", e);
        }
        if (!bound) {
            unbind();
            retry();
        }
    }

    /** A sideloaded app that only shares the package name must never receive key input. */
    private int systemAppUid(UserHandle user) {
        try {
            ApplicationInfo app = mContext.getPackageManager().getApplicationInfoAsUser(APP, 0, user);
            return app.enabled && (app.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? app.uid : -1;
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    private void retry() {
        if (mRetries < RETRY_MS.length) mHandler.postDelayed(mRetry, RETRY_MS[mRetries++]);
    }

    private void unbind() {
        mHandler.removeCallbacks(mRetry);
        endSession();
        Connection old = mBinding;
        mBinding = null;
        if (old == null) return;
        try {
            mContext.unbindService(old);
        } catch (IllegalArgumentException e) {
            Log.d(TAG, "Binding already removed");
        }
    }

    private void endSession() {
        Session old = mSession;
        mSession = null;
        if (old != null) old.actions.close();
    }

    private record Session(IAssistKeyInput input, AssistKeyActions actions) {}

    private final class Connection implements ServiceConnection {
        final int user;
        final int uid;

        Connection(int user, int uid) {
            this.user = user;
            this.uid = uid;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (this != mBinding) return;
            endSession();
            IAssistKeyInput input = IAssistKeyInput.Stub.asInterface(binder);
            AssistKeyActions actions =
                    new AssistKeyActions(mContext, user, uid, APP, WAKE_LOCK_MS);
            try {
                // An older app ignores this call and still receives keys.
                input.attach(actions);
            } catch (RemoteException e) {
                // onServiceDisconnected follows and Android reconnects.
                Log.w(TAG, "AsteroidsParts died while connecting", e);
                return;
            }
            mSession = new Session(input, actions);
            mRetries = 0;
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            // Android restarts the service and reconnects this binding.
            if (this == mBinding) endSession();
        }

        @Override
        public void onBindingDied(ComponentName name) {
            if (this != mBinding) return;
            unbind();
            retry();
        }

        @Override
        public void onNullBinding(ComponentName name) {
            if (this == mBinding) unbind();
        }
    }
}
