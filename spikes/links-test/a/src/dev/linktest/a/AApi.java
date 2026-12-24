package dev.linktest.a;

public final class AApi {

    public interface Callback {
        String call(String text);
    }

    /** Set in setup. The other mod only sees it if both really share this class. */
    static volatile boolean ready;

    private AApi() {}

    public static String ask(Callback callback) {
        return "A ready=" + ready + ", answer=" + callback.call("hello from A");
    }
}