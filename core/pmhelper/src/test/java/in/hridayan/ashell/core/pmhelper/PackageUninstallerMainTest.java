package in.hridayan.ashell.core.pmhelper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PackageUninstallerMainTest {

    @Test
    public void parseArgs_returnsNullForEmptyInput() {
        assertNull(PackageUninstallerMain.parseArgs(null));
        assertNull(PackageUninstallerMain.parseArgs(new String[0]));
    }

    @Test
    public void parseArgs_parsesUserKeepDataAndVersionCode() {
        PackageUninstallerMain.ParsedArgs parsed = PackageUninstallerMain.parseArgs(
                new String[]{"--user", "current", "-k", "--versionCode", "42", "com.android.egg"}
        );

        assertNotNull(parsed);
        assertEquals(SystemPackageUninstaller.USER_CURRENT, parsed.userId);
        assertTrue(parsed.keepData);
        assertEquals(42L, parsed.versionCode);
        assertEquals("com.android.egg", parsed.packageName);
    }

    @Test
    public void parseArgs_parsesAllUsersAndNumericUser() {
        PackageUninstallerMain.ParsedArgs allUsers = PackageUninstallerMain.parseArgs(
                new String[]{"--user", "all", "--", "com.example.system"}
        );
        PackageUninstallerMain.ParsedArgs userZero = PackageUninstallerMain.parseArgs(
                new String[]{"-user", "0", "com.example.system"}
        );

        assertNotNull(allUsers);
        assertEquals(SystemPackageUninstaller.USER_ALL, allUsers.userId);
        assertFalse(allUsers.keepData);
        assertEquals(SystemPackageUninstaller.VERSION_CODE_HIGHEST, allUsers.versionCode);
        assertEquals("com.example.system", allUsers.packageName);

        assertNotNull(userZero);
        assertEquals(0, userZero.userId);
    }

    @Test
    public void uninstallOutcome_factoriesExposeExpectedFlagsAndMessage() {
        UninstallOutcome ok = UninstallOutcome.success("Success");
        UninstallOutcome err = UninstallOutcome.failure("Failure [DELETE_FAILED_INTERNAL_ERROR]");

        assertTrue(ok.succeeded);
        assertEquals("Success", ok.message);
        assertFalse(err.succeeded);
        assertEquals("Failure [DELETE_FAILED_INTERNAL_ERROR]", err.message);
    }
}
