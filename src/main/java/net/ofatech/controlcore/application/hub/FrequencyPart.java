package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.application.frequencies.FrequencyService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.frequency.Frequency;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;

/** The frequencies on the Land page: the player's own, and for an admin everybody else's. */
final class FrequencyPart {

    private static final int MOST = 30;

    private final PlayerId player;
    private final FrequencyService frequencies;
    private final Translator tr;

    FrequencyPart(PlayerId player, FrequencyService frequencies, Translator tr) {
        this.player = player;
        this.frequencies = frequencies;
        this.tr = tr;
    }

    void addOwn(List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        Optional<PlayerId> who = Optional.of(player);
        elements.add(HubElement.Heading.of(
                "frequencies-heading", Text.key("controlcore.land.frequencies", "My frequencies")));
        List<Frequency> mine = frequencies.all(who).stream()
                .filter(one -> one.owner().equals(player))
                .toList();
        if (!mine.isEmpty()) {
            elements.add(grid("frequencies", mine, actions));
        }
        elements.add(HubElement.Field.of(
                "frequency-new", Text.key("controlcore.land.new_frequency", "New frequency"), "", Frequency.MAX_NAME));
        actions.put(
                "frequency-new",
                click -> reply(frequencies.create(player, click.value().orElse(""), false, who)));
    }

    /** For admins. The search is the one that also narrows the claims. */
    void addOthers(String search, List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        String wanted = search.toLowerCase(Locale.ROOT);
        List<Frequency> others = frequencies.all(Optional.of(player)).stream()
                .filter(one -> !one.owner().equals(player))
                .filter(one -> (one.name() + " " + frequencies.ownerName(one))
                        .toLowerCase(Locale.ROOT)
                        .contains(wanted))
                .toList();
        if (others.isEmpty()) {
            return;
        }
        elements.add(HubElement.Heading.of(
                "all-frequencies-heading", Text.key("controlcore.land.all_frequencies", "All frequencies")));
        if (others.size() > MOST) {
            elements.add(HubElement.Paragraph.of(
                    "more-frequencies",
                    Text.key("controlcore.land.more", "Showing {shown} of {all}. Search to find the others.")
                            .with("shown", MOST)
                            .with("all", others.size())));
        }
        elements.add(grid("all-frequencies", others.subList(0, Math.min(MOST, others.size())), actions));
    }

    private CardGrid grid(String id, List<Frequency> shown, Map<String, Function<HubClick, HubReply>> actions) {
        Map<String, List<HubElement>> details = new LinkedHashMap<>();
        shown.forEach(one -> details.put(one.id(), details(one, actions)));
        return CardGrid.of(
                        id,
                        shown.stream()
                                .map(one -> Card.of(one.id(), Text.of(one.name()), Text.of(frequencies.line(one, tr))))
                                .toList())
                .withDetails(details);
    }

    private List<HubElement> details(Frequency one, Map<String, Function<HubClick, HubReply>> actions) {
        Optional<PlayerId> who = Optional.of(player);
        String id = one.id();
        List<HubElement> elements = new ArrayList<>();
        elements.add(HubElement.Heading.of("frequency-name:" + id, Text.of(one.name())));
        elements.add(HubElement.Fact.of(
                "frequency-owner:" + id,
                Text.key("controlcore.land.owner", "Owner"),
                Text.of(frequencies.ownerName(one))));
        elements.add(HubElement.Field.of(
                "frequency-rename:" + id, Text.key("controlcore.land.name", "Name"), one.name(), Frequency.MAX_NAME));
        actions.put(
                "frequency-rename:" + id,
                click -> reply(frequencies.rename(id, click.value().orElse(""), who)));
        elements.add(HubElement.Toggle.of(
                "frequency-public:" + id, Text.key("controlcore.land.public", "Everybody may use it"), one.isPublic()));
        actions.put(
                "frequency-public:" + id,
                click ->
                        reply(frequencies.setPublic(id, click.value().orElse("").equals("true"), who)));
        elements.add(HubElement.Buttons.of(
                "frequency-delete-row:" + id,
                HubButton.of("frequency-delete:" + id, Text.key("controlcore.land.delete_frequency", "Delete"))
                        .dangerous()));
        actions.put("frequency-delete:" + id, click -> reply(frequencies.delete(id, who)));
        return elements;
    }

    private HubReply reply(Result<?> result) {
        return HubReply.of(Text.of(result.fold(done -> "", tr::error)));
    }
}
