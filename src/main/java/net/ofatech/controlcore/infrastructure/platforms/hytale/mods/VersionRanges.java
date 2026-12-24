package net.ofatech.controlcore.infrastructure.platforms.hytale.mods;

import com.hypixel.hytale.common.semver.Semver;
import com.hypixel.hytale.common.semver.SemverRange;

/** Version ranges as Hytale reads them in a manifest. */
public final class VersionRanges {

    private VersionRanges() {}

    public static boolean fits(String version, String range) {
        SemverRange wanted = SemverRange.fromString(range);
        return version.isBlank() || wanted.satisfies(Semver.fromString(version.strip()));
    }
}
