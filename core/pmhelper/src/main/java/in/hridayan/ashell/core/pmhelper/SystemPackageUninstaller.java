package in.hridayan.ashell.core.pmhelper;

import android.app.IActivityManager;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.ApplicationInfo;
import android.content.pm.IPackageInstaller;
import android.content.pm.IPackageManager;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.UserInfo;
import android.content.pm.VersionedPackage;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class SystemPackageUninstaller {
    public static final int USER_ALL = -1;
    public static final int USER_CURRENT = -2;
    public static final long VERSION_CODE_HIGHEST = -1L;

    private static final int DELETE_KEEP_DATA = 0x00000001;
    private static final int DELETE_ALL_USERS = 0x00000002;
    private static final int DELETE_SYSTEM_APP = 0x00000004;
    private static final int MATCH_UNINSTALLED_PACKAGES = 0x00002000;
    private static final String INTENT_SENDER_DESCRIPTOR = "android.content.IIntentSender";
    private static final String EXTRA_LEGACY_STATUS = "android.content.pm.extra.LEGACY_STATUS";
    private static final String SHELL_CALLER_PACKAGE = "com.android.shell";
    private static final long UNINSTALL_TIMEOUT_SECONDS = 30L;

    private SystemPackageUninstaller() {
    }

    public static UninstallOutcome uninstall(
            String packageName,
            int userId,
            boolean keepData,
            long versionCode
    ) {
        if (packageName == null || packageName.trim().isEmpty()) {
            return UninstallOutcome.failure("Failure [Unknown package: ]");
        }
        int effectiveUserId = resolveUserId(userId);
        try {
            IPackageManager packageManager = getIPackageManager();
            if (packageManager == null) {
                return UninstallOutcome.failure("Failure [DELETE_FAILED_INTERNAL_ERROR]");
            }
            PackageInfo packageInfo = queryPackageInfo(packageManager, packageName, effectiveUserId);
            if (packageInfo == null && effectiveUserId != USER_ALL) {
                return UninstallOutcome.failure("Failure [not installed for " + effectiveUserId + "]");
            }
            int flags = buildDeleteFlags(packageInfo, effectiveUserId, keepData);
            return executeInstallerUninstall(packageManager, packageName, effectiveUserId, versionCode, flags);
        } catch (Throwable t) {
            String detail = t.getMessage();
            if (detail == null || detail.trim().isEmpty()) {
                detail = t.getClass().getSimpleName();
            }
            return UninstallOutcome.failure("Failure [" + detail + "]");
        }
    }

    static int resolveUserId(int userId) {
        if (userId != USER_CURRENT) {
            return userId;
        }
        try {
            IBinder binder = ServiceManager.getService("activity");
            if (binder == null) {
                return 0;
            }
            IActivityManager activityManager = IActivityManager.Stub.asInterface(binder);
            UserInfo currentUser = activityManager != null ? activityManager.getCurrentUser() : null;
            if (currentUser != null) {
                return currentUser.id;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static int buildDeleteFlags(PackageInfo packageInfo, int userId, boolean keepData) {
        int flags = keepData ? DELETE_KEEP_DATA : 0;
        if (userId == USER_ALL) {
            return flags | DELETE_ALL_USERS;
        }
        if (isSystemApp(packageInfo)) {
            flags |= DELETE_SYSTEM_APP;
        }
        return flags;
    }

    private static boolean isSystemApp(PackageInfo packageInfo) {
        if (packageInfo == null || packageInfo.applicationInfo == null) {
            return false;
        }
        int appFlags = packageInfo.applicationInfo.flags;
        return (appFlags & ApplicationInfo.FLAG_SYSTEM) != 0
                || (appFlags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
    }

    private static UninstallOutcome executeInstallerUninstall(
            IPackageManager packageManager,
            String packageName,
            int userId,
            long versionCode,
            int flags
    ) throws RemoteException, InterruptedException {
        IPackageInstaller installer = packageManager.getPackageInstaller();
        if (installer == null) {
            return UninstallOutcome.failure("Failure [DELETE_FAILED_INTERNAL_ERROR]");
        }
        CallbackResult callbackResult = new CallbackResult();
        IntentSender statusReceiver = createCallbackIntentSender(callbackResult);
        VersionedPackage versionedPackage = new VersionedPackage(packageName, versionCode);
        int targetUserId = userId == USER_ALL ? 0 : userId;
        invokeUninstallWithFallbackCaller(
                installer,
                versionedPackage,
                flags,
                statusReceiver,
                targetUserId
        );
        Intent result = callbackResult.await(UNINSTALL_TIMEOUT_SECONDS);
        if (result == null) {
            return UninstallOutcome.failure("Failure [DELETE_FAILED_INTERNAL_ERROR]");
        }
        return mapIntentOutcome(result);
    }

    private static void invokeUninstallWithFallbackCaller(
            IPackageInstaller installer,
            VersionedPackage versionedPackage,
            int flags,
            IntentSender statusReceiver,
            int targetUserId
    ) throws RemoteException {
        try {
            installer.uninstall(versionedPackage, null, flags, statusReceiver, targetUserId);
        } catch (IllegalArgumentException | SecurityException e) {
            installer.uninstall(
                    versionedPackage,
                    SHELL_CALLER_PACKAGE,
                    flags,
                    statusReceiver,
                    targetUserId
            );
        }
    }

    private static UninstallOutcome mapIntentOutcome(Intent result) {
        int status = result.getIntExtra(PackageInstaller.EXTRA_STATUS, Integer.MIN_VALUE);
        if (status == PackageInstaller.STATUS_SUCCESS) {
            return UninstallOutcome.success("Success");
        }
        int legacyStatus = result.getIntExtra(EXTRA_LEGACY_STATUS, Integer.MIN_VALUE);
        String mappedLegacy = legacyStatusToString(legacyStatus);
        if (mappedLegacy != null) {
            return UninstallOutcome.failure("Failure [" + mappedLegacy + "]");
        }
        String statusMessage = result.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        if (statusMessage != null && !statusMessage.trim().isEmpty()) {
            return UninstallOutcome.failure("Failure [" + statusMessage.trim() + "]");
        }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            return UninstallOutcome.failure("Failure [DELETE_FAILED_USER_RESTRICTED]");
        }
        return UninstallOutcome.failure("Failure [DELETE_FAILED_INTERNAL_ERROR]");
    }

    private static String legacyStatusToString(int status) {
        switch (status) {
            case -1:
                return "DELETE_FAILED_INTERNAL_ERROR";
            case -2:
                return "DELETE_FAILED_DEVICE_POLICY_MANAGER";
            case -3:
                return "DELETE_FAILED_USER_RESTRICTED";
            case -4:
                return "DELETE_FAILED_OWNER_BLOCKED";
            case -5:
                return "DELETE_FAILED_ABORTED";
            case -6:
                return "DELETE_FAILED_USED_SHARED_LIBRARY";
            case -7:
                return "DELETE_FAILED_APP_PINNED";
            case -8:
                return "DELETE_FAILED_FOR_CHILD_PROFILE";
            default:
                return null;
        }
    }

    private static IPackageManager getIPackageManager() {
        IBinder binder = ServiceManager.getService("package");
        return binder != null ? IPackageManager.Stub.asInterface(binder) : null;
    }

    private static PackageInfo queryPackageInfo(
            IPackageManager packageManager,
            String packageName,
            int userId
    ) throws RemoteException {
        int queryUserId = userId == USER_ALL ? 0 : userId;
        if (Build.VERSION.SDK_INT >= 33) {
            return packageManager.getPackageInfo(packageName, (long) MATCH_UNINSTALLED_PACKAGES, queryUserId);
        }
        return packageManager.getPackageInfo(packageName, MATCH_UNINSTALLED_PACKAGES, queryUserId);
    }

    private static IntentSender createCallbackIntentSender(final CallbackResult result) {
        Binder callbackBinder = new Binder() {
            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                    throws RemoteException {
                if (code >= IBinder.FIRST_CALL_TRANSACTION && code <= IBinder.LAST_CALL_TRANSACTION) {
                    data.enforceInterface(INTENT_SENDER_DESCRIPTOR);
                }
                if (code == IBinder.FIRST_CALL_TRANSACTION) {
                    data.readInt();
                    Intent intent = data.readInt() != 0
                            ? Intent.CREATOR.createFromParcel(data)
                            : null;
                    result.complete(intent);
                    return true;
                }
                return super.onTransact(code, data, reply, flags);
            }
        };
        Parcel parcel = Parcel.obtain();
        try {
            parcel.writeStrongBinder(callbackBinder);
            parcel.setDataPosition(0);
            return IntentSender.readIntentSenderOrNullFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
    }

    private static final class CallbackResult {
        private final CountDownLatch latch = new CountDownLatch(1);
        private volatile Intent intent;

        void complete(Intent value) {
            this.intent = value;
            this.latch.countDown();
        }

        Intent await(long timeoutSeconds) throws InterruptedException {
            if (!this.latch.await(timeoutSeconds, TimeUnit.SECONDS)) {
                return null;
            }
            return this.intent;
        }
    }
}
