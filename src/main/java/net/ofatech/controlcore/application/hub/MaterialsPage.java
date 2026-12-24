package net.ofatech.controlcore.application.hub;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.application.materials.MaterialService;
import net.ofatech.controlcore.application.materials.MaterialWords;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.MaterialValue.Basis;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;

/** The materials for one open panel, which remembers what its player searched for. Only admins get the controls. */
final class MaterialsPage {

    private static final int SEARCH_LENGTH = 60;
    private static final int NUMBER_LENGTH = 30;
    private static final String EVERY_TYPE = "ALL";
    private static final String DEFAULT_ITEM = "default";

    private final PlayerId player;
    private final MaterialService materials;
    private final MaterialWords words;
    private final Translator tr;
    private String search = "";
    private String type = EVERY_TYPE;

    MaterialsPage(PlayerId player, MaterialService materials, Translator tr) {
        this.player = player;
        this.materials = materials;
        this.words = new MaterialWords(materials, tr);
        this.tr = tr;
    }

    HomePage.Shown read() {
        Map<String, Function<HubClick, HubReply>> actions = new HashMap<>();
        List<HubElement> elements = new ArrayList<>();
        elements.add(HubElement.Field.of(
                "search",
                Text.key("controlcore.materials.search", "Search by name, symbol or id"),
                search,
                SEARCH_LENGTH));
        actions.put("search", click -> {
            search = click.value().orElse("").strip();
            return HubReply.none();
        });
        elements.add(HubElement.Dropdown.of("type", Text.key("controlcore.materials.type", "Sort"), type, types()));
        actions.put("type", click -> {
            type = click.value().orElse(EVERY_TYPE);
            return HubReply.none();
        });

        List<Material> found = words.find(search).stream()
                .filter(material ->
                        type.equals(EVERY_TYPE) || material.type().name().equals(type))
                .toList();
        List<Material> shown = found.subList(0, Math.min(MaterialWords.MOST, found.size()));
        if (shown.isEmpty()) {
            elements.add(HubElement.Empty.of("none", Text.key("controlcore.materials.none", "No material fits.")));
        } else {
            if (shown.size() < found.size()) {
                elements.add(HubElement.Paragraph.of("more", MaterialWords.more(found.size())));
            }
            boolean admin = materials.mayChange(Optional.of(player));
            Map<String, List<HubElement>> details = new LinkedHashMap<>();
            shown.forEach(material -> details.put(material.id(), details(material, admin, actions)));
            elements.add(CardGrid.of("materials", shown.stream().map(this::card).toList())
                    .withDetails(details));
        }
        return new HomePage.Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(actions.get(click.elementId()))
                        .map(action -> action.apply(click))
                        .orElseGet(HubReply::none));
    }

    private Map<String, Text> types() {
        Map<String, Text> types = new LinkedHashMap<>();
        types.put(EVERY_TYPE, Text.key("controlcore.materials.type.all", "All"));
        for (Material.Type one : Material.Type.values()) {
            types.put(one.name(), Text.of(words.type(one)));
        }
        return types;
    }

    private Card card(Material material) {
        return Card.of(material.id(), material.name(), Text.of(words.type(material.type())))
                .withCorner(
                        Text.of(material.element().map(Material.Element::symbol).orElse("")));
    }

    /** Every id has the material in it, because the details of all cards are on one page. */
    private List<HubElement> details(
            Material material, boolean admin, Map<String, Function<HubClick, HubReply>> actions) {
        String id = material.id();
        List<HubElement> elements = new ArrayList<>();
        elements.add(HubElement.Heading.of("name:" + id, material.name()));
        elements.add(HubElement.Fact.of("id:" + id, Text.key("controlcore.materials.id", "Id"), Text.of(id)));
        material.element()
                .ifPresent(element -> elements.add(HubElement.Fact.of(
                        "element:" + id,
                        Text.key("controlcore.materials.element", "Symbol and atomic number"),
                        Text.of(element.symbol() + ", " + element.number()))));
        if (!material.madeOf().isEmpty()) {
            elements.add(HubElement.Fact.of(
                    "made-of:" + id,
                    Text.key("controlcore.materials.made_of", "Made of"),
                    Text.of(words.madeOf(material))));
        }
        for (ValueKind kind : materials.kinds()) {
            String on = ":" + id + "/" + kind.id();
            elements.add(HubElement.Fact.of("value" + on, kind.name(), Text.of(words.value(material, kind))));
            if (admin) {
                elements.addAll(controls(material, kind, on, actions));
            }
        }
        for (String form : materials.forms(id)) {
            String on = ":" + id + "/" + form;
            elements.add(HubElement.Fact.of(
                    "items" + on,
                    Text.key("controlcore.materials.items", "Items ({form})").with("form", form),
                    Text.of(String.join(", ", materials.items(id, form)))));
            if (admin) {
                elements.add(choice(id, form, "item" + on));
                actions.put("item" + on, click -> choose(id, form, click.value().orElse(DEFAULT_ITEM)));
            }
        }
        List<String> liquids = materials.liquids(id);
        if (!liquids.isEmpty()) {
            elements.add(HubElement.Fact.of(
                    "liquids:" + id,
                    Text.key("controlcore.materials.liquids", "Liquids"),
                    Text.of(String.join(", ", liquids))));
        }
        return elements;
    }

    private List<HubElement> controls(
            Material material, ValueKind kind, String on, Map<String, Function<HubClick, HubReply>> actions) {
        Optional<MaterialValue> value = Optional.ofNullable(material.values().get(kind.id()));
        String now = value.filter(known -> known.low() == known.high())
                .map(known -> BigDecimal.valueOf(known.low()).toPlainString())
                .orElse("");
        List<HubElement> elements = new ArrayList<>();
        elements.add(HubElement.Field.of(
                "set" + on,
                Text.key("controlcore.materials.set", "Set for this server ({unit})")
                        .with("unit", kind.unit()),
                now,
                NUMBER_LENGTH));
        actions.put(
                "set" + on,
                click -> reply(materials.setValue(
                        material.id(), kind.id(), number(click.value().orElse("")), Optional.of(player))));
        if (value.filter(known -> known.basis() == Basis.SERVER).isPresent()) {
            elements.add(HubElement.Buttons.of(
                    "resets" + on,
                    HubButton.of("reset" + on, Text.key("controlcore.materials.reset", "Back to default"))));
            actions.put(
                    "reset" + on, click -> reply(materials.resetValue(material.id(), kind.id(), Optional.of(player))));
        }
        return elements;
    }

    private HubElement choice(String material, String form, String elementId) {
        Map<String, Text> options = new LinkedHashMap<>();
        options.put(DEFAULT_ITEM, Text.key("controlcore.materials.item_default", "Default"));
        materials.items(material, form).forEach(item -> options.put(item, Text.of(item)));
        Optional<String> chosen = materials.chosenItem(material, form);
        // Its mod may be gone; the admin still sees what was chosen.
        chosen.ifPresent(item -> options.putIfAbsent(item, Text.of(item)));
        return HubElement.Dropdown.of(
                elementId,
                Text.key("controlcore.materials.item", "Item machines make ({form})")
                        .with("form", form),
                chosen.orElse(DEFAULT_ITEM),
                options);
    }

    private HubReply choose(String material, String form, String item) {
        return reply(
                item.equals(DEFAULT_ITEM)
                        ? materials.resetPreferredItem(material, form, Optional.of(player))
                        : materials.setPreferredItem(material, form, item, Optional.of(player)));
    }

    /** Text that is no number becomes NaN, which the service refuses with its own message. */
    private static double number(String typed) {
        try {
            return Double.parseDouble(typed.strip());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private HubReply reply(Result<Void> result) {
        return HubReply.of(Text.of(result.fold(done -> "", tr::error)));
    }
}
