package dev.linktest.a;

import dev.linktest.b.BApi;

/** The only class here that names the other mod's classes, as a real link would do it. */
final class CallB {

    private CallB() {}

    static String run() {
        return BApi.ask(text -> "A got '" + text + "'");
    }
}