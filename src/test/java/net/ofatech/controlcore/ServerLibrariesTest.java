package net.ofatech.controlcore;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.hypixel.hytale.Main;
import java.net.URL;
import javax.annotation.Nonnull;
import org.bson.BsonDocument;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/** The mod ships no library, so a test that runs on another copy than the server's proves nothing. */
class ServerLibrariesTest {

    @Test
    void testsRunOnTheLibrariesInTheServerJar() {
        URL server = location(Main.class);
        for (Class<?> library : new Class<?>[] {Gson.class, BsonDocument.class, Vector3d.class, Nonnull.class}) {
            assertThat(location(library)).as(library.getName()).isEqualTo(server);
        }
    }

    private static URL location(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation();
    }
}
