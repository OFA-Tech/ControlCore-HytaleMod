package net.ofatech.controlcore.domain.guard;

/** Which failures of other code stay where they happened. */
public final class Failures {

    private Failures() {}

    /**
     * Called after the failure is logged: throws it on if the virtual machine cannot go on after it, such as running
     * out of memory. A stack overflow is over once it is caught.
     */
    public static void throwIfFatal(Throwable failure) {
        if (failure instanceof VirtualMachineError fatal && !(failure instanceof StackOverflowError)) {
            throw fatal;
        }
    }

    /** For a log that must not quote values: the kind of failure and where it happened, without any message. */
    public static Throwable withoutText(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        RuntimeException safe = new RuntimeException(root.getClass().getName());
        safe.setStackTrace(root.getStackTrace());
        return safe;
    }
}
