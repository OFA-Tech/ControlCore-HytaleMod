package net.ofatech.controlcore.upgrade;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Writes a value as text that is the same in every run; the same code made the expected files in 0.22.2. */
final class Canon {

    // ChangeRecord.mod is new in 0.28.0 and is checked on its own.
    private static final Set<String> IGNORED = Set.of("mod");

    private Canon() {}

    static String of(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value);
        return out.toString();
    }

    private static void write(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof Optional<?> optional) {
            if (optional.isEmpty()) {
                out.append("Optional.empty");
            } else {
                out.append("Optional[");
                write(out, optional.get());
                out.append(']');
            }
        } else if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, entry) -> sorted.put(of(key), entry));
            out.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> entry : sorted.entrySet()) {
                out.append(first ? "" : ", ").append(entry.getKey()).append('=');
                write(out, entry.getValue());
                first = false;
            }
            out.append('}');
        } else if (value instanceof Set<?> set) {
            List<String> items = new ArrayList<>();
            set.forEach(item -> items.add(of(item)));
            items.sort(null);
            out.append(items.stream().collect(Collectors.joining(", ", "{", "}")));
        } else if (value instanceof Collection<?> list) {
            out.append('[');
            boolean first = true;
            for (Object item : list) {
                out.append(first ? "" : ", ");
                write(out, item);
                first = false;
            }
            out.append(']');
        } else if (value instanceof CharSequence text) {
            out.append('"').append(text).append('"');
        } else if (value.getClass().isRecord() && !value.getClass().getName().startsWith("java.")) {
            out.append(value.getClass().getSimpleName()).append('(');
            boolean first = true;
            for (var component : value.getClass().getRecordComponents()) {
                if (IGNORED.contains(component.getName())) {
                    continue;
                }
                try {
                    var accessor = component.getAccessor();
                    accessor.setAccessible(true);
                    out.append(first ? "" : ", ").append(component.getName()).append('=');
                    write(out, accessor.invoke(value));
                    first = false;
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new IllegalStateException(e);
                }
            }
            out.append(')');
        } else {
            out.append(value);
        }
    }
}
