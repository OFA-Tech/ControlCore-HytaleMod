package dev.linktest.b;

public final class BApi {

    public interface Callback {
        String call(String text);
    }

    /** Set in setup. The other mod only sees it if both really share this class. */
    static volatile boolean ready;

    private BApi() {}

    public static String ask(Callback callback) {
        return "B ready=" + ready + ", answer=" + callback.call("hello from B");
    }
}