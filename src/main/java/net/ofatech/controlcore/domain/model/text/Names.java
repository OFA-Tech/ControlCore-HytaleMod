package net.ofatech.controlcore.domain.model.text;

/** What a name somebody types may hold. */
public final class Names {

    private Names() {}

    /**
     * No control characters, line breaks or text direction marks. Check it when a name is given, never when a file is
     * read, so one such name can't make the whole file unreadable.
     *
     * @param name the name
     * @return whether it holds nothing hidden
     */
    public static boolean plain(String name) {
        return name.codePoints().noneMatch(c -> {
            int type = Character.getType(c);
            return type == Character.CONTROL
                    || type == Character.FORMAT
                    || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR;
        });
    }
}
