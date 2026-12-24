package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.WaitingText;

public final class GsonWaitingText implements WaitingText {

    private static final Gson GSON = new Gson();

    private record SavedText(String key, String fallback, Map<String, String> params) {

        static SavedText of(Text text) {
            return new SavedText(text.key().orElse(null), text.fallback(), text.params());
        }

        Text text() {
            return new Text(Optional.ofNullable(key), fallback, params);
        }
    }

    private record SavedItem(
            String id, String modId, SavedText title, SavedText body, Map<String, SavedText> answers, String until) {

        static SavedItem of(WaitingItem item) {
            Map<String, SavedText> answers = new LinkedHashMap<>();
            item.answers().forEach((answer, label) -> answers.put(answer, SavedText.of(label)));
            return new SavedItem(
                    item.id(),
                    item.modId(),
                    SavedText.of(item.title()),
                    SavedText.of(item.body()),
                    answers,
                    item.until().map(Instant::toString).orElse(null));
        }

        WaitingItem item() {
            Map<String, Text> labels = new LinkedHashMap<>();
            answers.forEach((answer, label) -> labels.put(answer, label.text()));
            return new WaitingItem(
                    id,
                    modId,
                    title.text(),
                    body.text(),
                    labels,
                    Optional.ofNullable(until).map(Instant::parse));
        }
    }

    @Override
    public String write(List<WaitingItem> items) {
        return GSON.toJson(items.stream().map(SavedItem::of).toList());
    }

    @Override
    public List<WaitingItem> read(String json) {
        return Arrays.stream(GSON.fromJson(json, SavedItem[].class))
                .map(SavedItem::item)
                .toList();
    }
}
