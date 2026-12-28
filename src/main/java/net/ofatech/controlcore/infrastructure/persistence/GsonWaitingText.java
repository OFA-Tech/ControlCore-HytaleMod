package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.WaitingText;

public final class GsonWaitingText implements WaitingText {

    private static final Gson GSON = new Gson();
    private static final Gson AS_IT_WAS =
            new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    private record SavedText(String key, String fallback, Map<String, String> params) {

        static SavedText of(Text text) {
            return new SavedText(text.key().orElse(null), text.fallback(), text.params());
        }

        Text text() {
            return new Text(Optional.ofNullable(key), fallback, params);
        }
    }

    private record SavedPlayer(String id, String name) {

        PlayerInfo player() {
            return new PlayerInfo(PlayerId.of(UUID.fromString(id)), name);
        }
    }

    /** @param from null in items saved without a sender; {@code since} null without a start time */
    private record SavedItem(
            String id,
            String modId,
            SavedText title,
            SavedText body,
            Map<String, SavedText> answers,
            String until,
            SavedPlayer from,
            String since) {

        static SavedItem of(WaitingItem item) {
            Map<String, SavedText> answers = new LinkedHashMap<>();
            item.answers().forEach((answer, label) -> answers.put(answer, SavedText.of(label)));
            return new SavedItem(
                    item.id(),
                    item.modId(),
                    SavedText.of(item.title()),
                    SavedText.of(item.body()),
                    answers,
                    item.until().map(Instant::toString).orElse(null),
                    item.from()
                            .map(player -> new SavedPlayer(player.id().toString(), player.name()))
                            .orElse(null),
                    item.since().map(Instant::toString).orElse(null));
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
                    Optional.ofNullable(until).map(Instant::parse),
                    Optional.ofNullable(from).map(SavedPlayer::player),
                    Optional.ofNullable(since).map(Instant::parse));
        }
    }

    @Override
    public String write(List<WaitingItem> items, List<String> damaged) {
        JsonArray all = new JsonArray();
        items.forEach(item -> all.add(GSON.toJsonTree(SavedItem.of(item))));
        damaged.forEach(json -> all.add(JsonParser.parseString(json)));
        return AS_IT_WAS.toJson(all);
    }

    @Override
    public Found read(String json) {
        JsonElement saved = JsonParser.parseString(json);
        if (!saved.isJsonArray()) {
            return new Found(List.of(), List.of(json));
        }
        List<WaitingItem> items = new ArrayList<>();
        List<String> damaged = new ArrayList<>();
        for (JsonElement element : saved.getAsJsonArray()) {
            try {
                items.add(GSON.fromJson(element, SavedItem.class).item());
            } catch (RuntimeException e) {
                damaged.add(AS_IT_WAS.toJson(element));
            }
        }
        return new Found(items, damaged);
    }
}
