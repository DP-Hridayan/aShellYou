package in.hridayan.ashell.core.pmhelper;

import android.os.Looper;

public final class PackageUninstallerMain {
    private PackageUninstallerMain() {
    }

    public static void main(String[] args) {
        prepareMainLooperSafely();
        ParsedArgs parsed = parseArgs(args);
        if (parsed == null || parsed.packageName == null) {
            System.err.println("Failure [DELETE_FAILED_INTERNAL_ERROR]");
            System.exit(1);
            return;
        }
        UninstallOutcome outcome = SystemPackageUninstaller.uninstall(
                parsed.packageName,
                parsed.userId,
                parsed.keepData,
                parsed.versionCode
        );
        System.out.println(outcome.message);
        System.exit(outcome.succeeded ? 0 : 1);
    }

    @SuppressWarnings("deprecation")
    private static void prepareMainLooperSafely() {
        try {
            if (Looper.getMainLooper() == null) {
                Looper.prepareMainLooper();
            }
        } catch (Throwable ignored) {
        }
    }

    static ParsedArgs parseArgs(String[] args) {
        if (args == null || args.length == 0) {
            return null;
        }
        ParsedArgs parsed = new ParsedArgs();
        int i = 0;
        while (i < args.length) {
            String token = args[i];
            if ("-k".equals(token)) {
                parsed.keepData = true;
            } else if ("--user".equals(token) || "-user".equals(token)) {
                if (i + 1 >= args.length) {
                    return null;
                }
                i++;
                parsed.userId = parseUserId(args[i]);
            } else if ("--versionCode".equals(token)) {
                if (i + 1 >= args.length) {
                    return null;
                }
                i++;
                parsed.versionCode = parseLongOrDefault(
                        args[i],
                        SystemPackageUninstaller.VERSION_CODE_HIGHEST
                );
            } else if ("--".equals(token)) {
                if (i + 1 < args.length) {
                    parsed.packageName = args[i + 1];
                }
                break;
            } else if (!token.startsWith("-")) {
                parsed.packageName = token;
            }
            i++;
        }
        return parsed;
    }

    private static int parseUserId(String raw) {
        if ("all".equals(raw)) {
            return SystemPackageUninstaller.USER_ALL;
        }
        if ("current".equals(raw)) {
            return SystemPackageUninstaller.USER_CURRENT;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return SystemPackageUninstaller.USER_ALL;
        }
    }

    private static long parseLongOrDefault(String raw, long fallback) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    static final class ParsedArgs {
        int userId = SystemPackageUninstaller.USER_ALL;
        boolean keepData;
        long versionCode = SystemPackageUninstaller.VERSION_CODE_HIGHEST;
        String packageName;
    }
}
