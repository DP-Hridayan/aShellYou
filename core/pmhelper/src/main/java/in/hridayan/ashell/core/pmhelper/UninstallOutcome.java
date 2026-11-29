package in.hridayan.ashell.core.pmhelper;

public final class UninstallOutcome {
    public final boolean succeeded;
    public final String message;

    private UninstallOutcome(boolean succeeded, String message) {
        this.succeeded = succeeded;
        this.message = message;
    }

    public static UninstallOutcome success(String message) {
        return new UninstallOutcome(true, message);
    }

    public static UninstallOutcome failure(String message) {
        return new UninstallOutcome(false, message);
    }
}
