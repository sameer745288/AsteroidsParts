/*
 * SPDX-License-Identifier: Apache-2.0
 */

package dev.sam.assistkey;

import android.app.ActivityManager;
import android.app.UserSwitchObserver;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.IRemoteCallback;
import android.os.Looper;
import android.os.RemoteException;
import android.os.UEventObserver;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Log;

/**
 * Keeps the Glyph runtime bound for the unlocked foreground system user.
 *
 * Frames, user settings and feature logic stay in the apps. All state is confined to the main
 * thread. It does nothing unless the product ships the GLYPH_HOST feature.
 */
final class GlyphHost {
    private static final String TAG = "AsteroidsGlyphHost";
    private static final String FEATURE = "dev.sam.asteroidsparts.GLYPH_HOST";
    private static final String CLIENT = "dev.sam.asteroidsparts";
    private static final String ENGINE = "dev.sam.glyphengine";
    private static final String CONTROL = ENGINE + ".CONTROL";
    private static final String DRIVER = ENGINE + ".DRIVER";
    private static final ComponentName RUNTIME = new ComponentName(CLIENT,
            CLIENT + ".features.glyph.runtime.GlyphRuntimeService");
    private static final ComponentName WRITER = new ComponentName(ENGINE,
            ENGINE + ".GlyphEngineService");
    private static final String DEVICE_PATH =
            "/devices/platform/soc/8c0000.qcom,qupv3_1_geni_se/880000.i2c/i2c-7/7-003a";
    private static final long[] RETRY_MS = {1000, 5000, 30000};

    private final Context mContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mRetry = this::reconcile;
    private boolean mBlocked;
    private int mRetries;
    private Connection mBinding;

    private GlyphHost(Context context) {
        mContext = context;
    }

    static void start(Context context) {
        if (!context.getPackageManager().hasSystemFeature(FEATURE)) return;
        GlyphHost host = new GlyphHost(context);
        host.mHandler.post(host::register);
    }

    private void register() {
        IntentFilter unlocked = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
        mContext.registerReceiverAsUser(mChanges, UserHandle.SYSTEM, unlocked, null, mHandler);

        IntentFilter packages = new IntentFilter();
        packages.addAction(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packages.addDataScheme("package");
        mContext.registerReceiverAsUser(mChanges, UserHandle.SYSTEM, packages, null, mHandler);

        try {
            ActivityManager.getService().registerUserSwitchObserver(mUsers, TAG);
        } catch (RemoteException e) {
            // Without switch events, another user could keep the lights. Stay unbound.
            Log.e(TAG, "Cannot observe user switches", e);
            return;
        }
        mResets.startObserving("ASTEROIDS_GLYPH_RESET=1");
        reconcile();
    }

    private final BroadcastReceiver mChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getData() != null) {
                String name = intent.getData().getSchemeSpecificPart();
                if (!CLIENT.equals(name) && !ENGINE.equals(name)) return;
                unbind();
            }
            mRetries = 0;
            if (!Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())) reconcile();
        }
    };

    private final UserSwitchObserver mUsers = new UserSwitchObserver() {
        @Override
        public void onUserSwitching(int newUserId, IRemoteCallback reply) throws RemoteException {
            if (newUserId != UserHandle.USER_SYSTEM) updateUser(true);
            super.onUserSwitching(newUserId, reply);
        }

        @Override
        public void onUserSwitchComplete(int newUserId) {
            updateUser(newUserId != UserHandle.USER_SYSTEM);
        }
    };

    private void updateUser(boolean blocked) {
        mHandler.post(() -> {
            mBlocked = blocked;
            mRetries = 0;
            reconcile();
        });
    }

    private boolean eligible() {
        if (mBlocked || ActivityManager.getCurrentUser() != UserHandle.USER_SYSTEM) return false;
        UserManager users = mContext.getSystemService(UserManager.class);
        return users != null && users.isUserUnlocked(UserHandle.SYSTEM);
    }

    /** Both components are off by default, so a missing service means Glyph is not enabled. */
    private boolean trusted() throws PackageManager.NameNotFoundException {
        PackageManager pm = mContext.getPackageManager();
        ServiceInfo client = pm.getServiceInfo(RUNTIME, 0);
        ServiceInfo engine = pm.getServiceInfo(WRITER, 0);
        return !client.exported && engine.exported && CONTROL.equals(engine.permission)
                && client.enabled && engine.enabled
                && client.applicationInfo.enabled && engine.applicationInfo.enabled
                && (client.applicationInfo.flags & engine.applicationInfo.flags
                        & ApplicationInfo.FLAG_SYSTEM) != 0
                && client.applicationInfo.uid != engine.applicationInfo.uid
                && pm.checkSignatures(CLIENT, ENGINE) == PackageManager.SIGNATURE_MATCH
                && pm.checkPermission(CONTROL, CLIENT) == PackageManager.PERMISSION_GRANTED
                && pm.checkPermission(DRIVER, ENGINE) == PackageManager.PERMISSION_GRANTED
                && pm.checkPermission(DRIVER, CLIENT) != PackageManager.PERMISSION_GRANTED;
    }

    private void reconcile() {
        mHandler.removeCallbacks(mRetry);
        if (!eligible()) {
            unbind();
            return;
        }
        if (mBinding != null) return;
        Connection binding = new Connection();
        mBinding = binding;
        boolean bound = false;
        try {
            if (!trusted()) {
                mBinding = null;
                return;
            }
            bound = mContext.bindServiceAsUser(new Intent().setComponent(RUNTIME), binding,
                    Context.BIND_AUTO_CREATE, UserHandle.SYSTEM);
        } catch (PackageManager.NameNotFoundException disabled) {
            // Wait for a package change or user transition.
            mBinding = null;
            return;
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot bind the Glyph runtime", e);
        }
        if (!bound) {
            unbind();
            retry();
        }
    }

    private void retry() {
        if (mRetries < RETRY_MS.length) mHandler.postDelayed(mRetry, RETRY_MS[mRetries++]);
    }

    private void unbind() {
        mHandler.removeCallbacks(mRetry);
        Connection old = mBinding;
        mBinding = null;
        if (old == null) return;
        try {
            mContext.unbindService(old);
        } catch (IllegalArgumentException e) {
            Log.d(TAG, "Binding already removed");
        }
    }

    private final class Connection implements ServiceConnection {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (this != mBinding) return;
            if (eligible()) mRetries = 0;
            else unbind();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            // Android reconnects this binding while the user is still eligible.
            if (this == mBinding && !eligible()) unbind();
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

    private final UEventObserver mResets = new UEventObserver() {
        @Override
        public void onUEvent(UEvent event) {
            if (!"change".equals(event.get("ACTION")) || !"i2c".equals(event.get("SUBSYSTEM"))
                    || !DEVICE_PATH.equals(event.get("DEVPATH"))
                    || !"1".equals(event.get("ASTEROIDS_GLYPH_RESET"))) return;
            mHandler.post(() -> {
                if (mBinding == null || !eligible()) return;
                Intent reset = new Intent(ENGINE + ".RESET").setPackage(CLIENT)
                        .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY);
                mContext.sendBroadcastAsUser(reset, UserHandle.SYSTEM, CONTROL);
            });
        }
    };
}
