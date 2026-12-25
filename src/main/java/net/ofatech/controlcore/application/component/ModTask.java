package net.ofatech.controlcore.application.component;

public interface ModTask {

    TaskSchedule schedule();

    void run();

    /** False for a watcher that must run while another timer is stuck; only for repeating tasks. */
    default boolean takesTurns() {
        return true;
    }

    default boolean runOnShutdown() {
        return false;
    }
}
