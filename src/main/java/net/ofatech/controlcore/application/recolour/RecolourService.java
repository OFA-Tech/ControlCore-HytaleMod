package net.ofatech.controlcore.application.recolour;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.RecolourApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.Palette;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.RecolourPictures;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(RecolourApi.class)
public final class RecolourService implements RecolourApi {

    private static final int MAX_TARGETS = 512;
    private static final int MAX_PARTS = 3;
    private static final String DEFAULT = "default";

    private record Colour(int defaultRgb, Setting<String> choice) {}

    private record Entry(String source, String mask, List<String> colourNames) {}

    private final SettingsRegistry settings;
    private final RecolourPictures pictures;
    private final Log log;
    private final Map<String, Colour> colours = new LinkedHashMap<>();
    private final Map<String, Entry> targets = new LinkedHashMap<>();
    private boolean painted;

    public RecolourService(SettingsRegistry settings, RecolourPictures pictures, Log log) {
        this.settings = settings;
        this.pictures = pictures;
        this.log = log;
    }

    @Override
    public synchronized Result<Void> colour(String name, int defaultRgb) {
        if (painted) {
            return tooLate(name);
        }
        Result<SettingId> id = SettingId.parse(name);
        // parse forgives capitals and spaces; the name here is also the key mods register pictures with.
        if (!id.isSuccess() || !id.value().toString().equals(name)) {
            return refused(name, "BadName", "A colour is named yourmod:some-name, in lower case.");
        }
        if (colours.containsKey(name)) {
            return refused(name, "Taken", "That name is already in use.");
        }
        SettingType<String> type =
                SettingType.choice(Stream.concat(Stream.of(DEFAULT), Palette.COLOURS.keySet().stream())
                        .toArray(String[]::new));
        Result<Setting<String>> choice = settings.register(SettingDefinition.server(
                        id.value().namespace(), id.value().key(), type, DEFAULT)
                .describedAs(Text.key(
                        "controlcore.settings.recolour.desc", "The colour of this part. Applies after a restart."))
                .optionsKey("controlcore.colours"));
        if (!choice.isSuccess()) {
            return refused(name, "Taken", "That name is already in use.");
        }
        colours.put(name, new Colour(defaultRgb & 0xFFFFFF, choice.value()));
        return Result.success();
    }

    @Override
    public synchronized Result<Void> register(String target, String source, String mask, String... colourNames) {
        String who = colourNames == null || colourNames.length == 0 ? target : colourNames[0] + " " + target;
        if (painted) {
            return tooLate(who);
        }
        if (!isPicture(target) || !isPicture(source) || mask != null && !isPicture(mask)) {
            return refused(who, "BadFile", "A picture is a .png path under Common/.");
        }
        int most = mask == null ? 1 : MAX_PARTS;
        if (colourNames == null || colourNames.length == 0 || colourNames.length > most) {
            return refused(who, "BadColours", "Name one colour without a mask, one to three with it.");
        }
        for (String name : colourNames) {
            if (name == null || !colours.containsKey(name)) {
                return refused(who, "UnknownColour", "Declare each colour before you use it.");
            }
        }
        if (targets.containsKey(target)) {
            return refused(who, "Taken", "That target is already registered.");
        }
        if (targets.size() >= MAX_TARGETS) {
            return refused(who, "TooMany", "There are already 512 recoloured pictures.");
        }
        targets.put(target, new Entry(source, mask, List.of(colourNames)));
        return Result.success();
    }

    synchronized void paint() {
        painted = true;
        List<RecolourPictures.Job> jobs = new ArrayList<>();
        targets.forEach((target, entry) -> jobs.add(new RecolourPictures.Job(
                target,
                entry.source(),
                entry.mask(),
                entry.colourNames().stream().map(this::chosen).toList(),
                entry.colourNames().getFirst().split(":")[0])));
        if (!jobs.isEmpty()) {
            pictures.paint(jobs);
        }
    }

    private int chosen(String name) {
        Colour colour = colours.get(name);
        return Palette.COLOURS.getOrDefault(colour.choice().get(), colour.defaultRgb());
    }

    private static boolean isPicture(String name) {
        return name != null
                && name.endsWith(".png")
                && !name.startsWith("/")
                && name.indexOf('\\') < 0
                && !List.of(name.split("/")).contains("..");
    }

    private Result<Void> tooLate(String who) {
        return refused(who, "TooLate", "Colours are added while mods are set up.");
    }

    // Read by the mod's author in the log, so it stays in English.
    private Result<Void> refused(String who, String code, String why) {
        log.warn("Recolour refused " + who + ": " + why);
        return Result.failure(Error.validation("Recolour." + code, Text.of(why)));
    }
}
