package net.ofatech.controlcore.domain.model.hub;

import java.util.Map;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A look for ControlCore's pages, toasts and warnings: named colours and styles, and the pictures they use.
 *
 * @param id lower case letters, digits and single dashes, for example {@code blood-moon}
 * @param name its name
 * @param kit the text of its {@code Kit.ui}; it must define every name that ControlCore's own {@code Slate} kit defines
 * @param sprites its pictures by file name, for example {@code panel@2x.png}
 * @since API 2.8.0
 */
public record Theme(String id, Text name, String kit, Map<String, byte[]> sprites) {

    private static final Pattern ID = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    private static final Pattern SPRITE = Pattern.compile("[A-Za-z0-9_@-]+\\.png");

    /** Checks the values. */
    public Theme {
        if (id == null || !ID.matcher(id).matches()) {
            throw new DomainException("Not a look id: " + id);
        }
        Guard.notNull(name, "name");
        Guard.notBlank(kit, "kit");
        sprites = Map.copyOf(Guard.notNull(sprites, "sprites"));
        for (String sprite : sprites.keySet()) {
            if (!SPRITE.matcher(sprite).matches()) {
                throw new DomainException("Not a plain .png file name: " + sprite);
            }
        }
    }

    /**
     * Makes a look.
     *
     * @param id its id, for example {@code blood-moon}
     * @param name its name
     * @param kit the text of its {@code Kit.ui}
     * @param sprites its pictures by file name
     * @return the look
     */
    public static Theme of(String id, Text name, String kit, Map<String, byte[]> sprites) {
        return new Theme(id, name, kit, sprites);
    }
}
