package android.content.pm;

import android.content.IntentSender;
import android.os.IInterface;
import android.os.RemoteException;

public interface IPackageInstaller extends IInterface {

    void uninstall(
        VersionedPackage versionedPackage,
        String callerPackage,
        int flags,
        IntentSender statusReceiver,
        int userId
    ) throws RemoteException;
}
