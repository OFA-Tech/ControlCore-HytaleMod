package dev.linktest.b;

import dev.linktest.a.AApi;

/** The only class here that names the other mod's classes, as a real link would do it. */
final class CallA {

    private CallA() {}

    static String run() {
        return AApi.ask(text -> "B got '" + text + "'");
    }
}