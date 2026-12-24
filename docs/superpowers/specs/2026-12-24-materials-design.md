# Shared materials list: design

Status: approved by the lead on 2026-12-24, with the changes marked **[lead]**. Target: ControlCore 0.25.0, API 2.9.0, on
its own branch on top of the hub.

It replaces the section "Later stage: elements and materials" of `2026-12-23-mod-links-and-materials-design.md`.
Marks: **[owner, n]** is point n of section 9 in `FRAMEWORK-PLAN.md`. **[call]** is my choice. **[test]** can only be seen
in the game.

## What it does

- ControlCore knows all 118 elements and the materials more than one mod needs, with real values and where each value
  comes from **[owner, 17 and 21]**.
- A machine asks for "iron, as a bar" instead of one item, so bars from any mod work.
- Admins and addons can change values and add materials.
- Being on the list puts nothing in the world **[owner, 17]**.

Not in this design: new items, ores in the ground, recipes, alloys and refined fuels (TechnicalCore), moon materials
(MultiversalTale), and what radiation does.

## 1. A material

One list holds everything. An element is a material that has an atomic number, so there is no second list to keep equal.

| Part | Example |
|---|---|
| Id, `modId:name` in lower case | `controlcore:iron`, `technicalcore:diesel` |
| Name in the three languages | Iron, Ferro, Hierro |
| Kind | element, mixture (alloys too), compound, fantasy |
| Symbol and atomic number, elements only | Fe, 26 |
| Made of, with shares if known | bronze: copper and tin, shares unknown |
| Values | density 7.874 g/cm³ |

This is the id form TechnicalCore proposed for its pipes. Water is `controlcore:water`.

**Values in the first version:** atomic weight, density, melting point, boiling point. A mod can add its own kind of value,
such as `technicalcore:heating-value`. The unit belongs to the kind, not to each value, so every density is in g/cm³ and a
machine never has to convert.

**Each value has:** a number or a range (LANL gives 23 to 24 g/cm³ for seaborgium), the conditions, the source, and whether
it was measured, predicted, or the source does not say.

**Unknown is an answer of its own [owner, 21].** The API returns an empty `Optional`, never 0, and the page says "unknown".
A mod that needs the number must say what it does without it. A value set by an admin is marked "set on this server".

## 2. Where the numbers come from

The research table came from PubChem and is not cleared. I read three more sets of terms on 2026-12-24:

| Source | What its terms say | Use |
|---|---|---|
| Los Alamos National Laboratory (LANL), [web policies](https://www.lanl.gov/lanl-resources/web-policies) | "The public may copy and use this information without charge, provided that this Notice and any statement of authorship are reproduced on all copies." | The four values of all elements |
| IAEA, [terms of use](https://www.iaea.org/about/terms-of-use) | Content may be adapted and copied "for use in commercial and non-commercial products or services", with credit and no implied endorsement. Its databases may hold data from others. I read this sentence in a search result, because the page blocked my second visit | Half-lives, later, with the radiation design |
| Jefferson Lab, [notice](https://www.jlab.org/privacy-and-security-notice) | Images only, for non-commercial use | Not used |

LANL's 118 element pages, read by script:

| Value | Pages with a number | Compared with the research table |
|---|---|---|
| Atomic weight | 118 | 5 differ by more than 0.5%: lithium by rounding, 4 artificial elements by the isotope chosen |
| Density | 118 | 18 of 96 differ by more than 3%. **Nine are a mistake on LANL's side** |
| Melting point | 110 | 2 of 102 differ by more than 2% |
| Boiling point | 106 | 14 of 93 differ by more than 3% |

- **The nine:** nitrogen, oxygen, fluorine, neon, chlorine, argon, krypton, xenon and radon are given in grams per litre but
  labelled g/cm³, so 1,000 times too high. We ship them corrected. The table keeps the original number and unit, and the
  page shows "corrected from g/L" beside the value **[lead]**.
- Nothing is rounded in the table, only on the screen **[lead]**.
- Where good sources disagree, we ship LANL's number. We never average.
- LANL marks many values of the heaviest elements as predicted, and we keep that mark.
- Helium has no melting point there and stays unknown. Arsenic boils below its melting point, which is right: it turns to
  gas without melting at normal pressure. Carbon has the same number for both, for the same reason.
- LANL's notice must travel with every copy. The repo has no `NOTICE` file and the jar holds no licence text today, so step 2
  adds the file and packs it into the jar. The page names the source of each value.

The numbers live in one table in the repo with the page and the date read for each row. A script in `tools/` reads the
pages again and shows what changed. The server never goes online for this.

**Everything that is not an element** needs its own cleared source before a number ships. Until then the material is listed
with unknown values.

## 3. What ships first

| Group | Entries |
|---|---|
| Elements | all 118 |
| Real materials Hytale has | water, lava, bronze |
| Hytale's fantasy metals, no atomic number, values unknown | adamantite, mithril, onyxium, prisma |

Copper, iron, gold, silver, cobalt and thorium are elements, so Hytale's bars and ores of them point there.

The other minerals, liquids and fuels of **[owner, 21]** follow as data, without code, once their sources are cleared. The
research files mostly rest on PubChem, the Handbook of Mineralogy, Wikipedia and Engineering ToolBox, whose terms are
unread or do not fit. Shipping hundreds of rows of "unknown" would help nobody.

**Open work for [owner, 21]**, each waiting for a source whose terms somebody has read in full:

- [ ] ores and minerals
- [ ] liquids other than water and lava
- [ ] fuels
- [ ] alloys: the shares in bronze, and the others
- [ ] values for water, lava and bronze themselves
- [ ] half-lives and isotopes, with the radiation design. The IAEA is not cleared until its page has been read in full

## 4. Items

A second list says which item is which material in which form: `Ingredient_Bar_Iron` is `controlcore:iron` as `bar`.

- Forms are plain ids. ControlCore starts with `ore`, `bar` and `liquid`; a mod can add `dust` or `plate`.
- ControlCore fills in Hytale's 11 bars and 10 ores, and the water and lava blocks in all their variants. Hytale's own names
  stay inside the adapter.
- A mod adds its items in `setup()`. Items players already hold are never converted.
- **Two mods that link the same item to different materials [lead]:** the clash rule of every other list decides, the higher
  priority and then the mod id that comes first in the alphabet, whatever the loading order. The clash is on the Health tab
  under Clashes with both mods' names. ControlCore's own links have priority 0.
- **Which item a machine makes** when several mods have one: the admin's choice, then Hytale's, then ControlCore's, then the
  mod id that comes first in the alphabet.

**Machines** ask ControlCore ("is this stack iron as a bar?"). That is our own code and needs nothing from Hytale.

**Hytale's own workbenches** can ask for a tag in a recipe (`ItemTag`; one of Hytale's recipes does, `Family=Seeds`). In
0.8.3 every bar has only the tag `Type=Ingredient`, and all metals except bronze share one resource type, `Metal_Bars`, so
Hytale cannot tell iron from gold by tag.

- **Plan:** when Hytale has loaded its items, ControlCore adds one tag to those on the list, for example
  `Material=controlcore:iron/bar`. A recipe then uses that text. Hytale's files are not changed.
- **From the 0.8.3 source:** `AssetExtraInfo.Data.putTags` is public, containers check the tags on the item itself, and the
  item sent to players carries them. The separate index behind `getKeysForTag` is filled before that moment and will not
  know our tag. NPC attitudes and some objectives use that index, recipes in containers do not.
- **[test]** The workbench window shows and accepts such a recipe. **If it does not:** recipes at Hytale's benches name
  items, and only our machines take any mod's bar. All of it sits in one adapter.

## 5. Changing things

The first that has a value wins:

1. what an admin set on this server
2. what an addon changed, by the clash rule all lists use (priority, then mod id)
3. the material's own entry

Admin changes are stored in `materials.json` with a save version, so they can be edited there too while the server is
stopped **[owner, 17]**. Changes for a material whose mod is missing are kept.

| Page | Command | API |
|---|---|---|
| Search the list, filter by sort | `/cc-materials [--search=<text>]` | `all()`, `find(id)` |
| One material: values, sources, items | `/cc-material <id>` | `value(id, kind)`, `items(id, form)` |
| Change a value | `/cc-material-set <id> <value> <number>` | `setValue` |
| Back to the default | `/cc-material-reset <id> <value>` | `resetValue` |
| Choose the item machines make, or take the choice back | `/cc-material-item <id> <form> <item>`, `/cc-material-item-reset <id> <form>` | `setPreferredItem`, `resetPreferredItem` |

- Everyone may look. Only admins may change, and each change is in History, where it can be undone.
- **Through the API too [lead]:** `actingFor(player)` gives the same API with that player's rights, as in the other APIs. A
  change made with it is in History under that player's name, and is refused if the player is not an admin. Without it a mod
  acts with full rights and History says "a mod".
- The page is **Materials**, in the server group of the menu for admins. Players reach it through the command and through
  links from other pages; it can move into the guide when that exists **[call]**.
- Numbers are checked: finite, above zero, and a melting or boiling point in kelvin.

## 6. API sketch

```java
public interface MaterialsApi {
    MaterialsApi actingFor(PlayerId player);

    Subscription add(String modId, int priority, Material material);
    Subscription addKind(String modId, int priority, ValueKind kind);
    Subscription changeValue(String modId, int priority, String materialId, String kindId, MaterialValue value);
    List<Material> all();
    Optional<Material> find(String materialId);
    List<ValueKind> kinds();
    Optional<MaterialValue> value(String materialId, String kindId);

    Subscription addItem(String modId, int priority, String itemId, String materialId, String form);
    Optional<MaterialForm> ofItem(String itemId);
    Optional<String> ofLiquid(String hytaleFluidId);
    List<String> items(String materialId, String form);
    Optional<String> preferredItem(String materialId, String form);

    Result<Void> setValue(String materialId, String kindId, double number);
    Result<Void> resetValue(String materialId, String kindId);
    Result<Void> setPreferredItem(String materialId, String form, String itemId);
}
```

`MaterialChanged` is sent when a value or a preferred item changes, so a machine can keep what it read. The records get
factory methods, as in the hub, so later fields do not break addons.

## 7. Build order

1. Materials, values, the three levels of change, `materials.json`.
2. The element table, the script, and a new `NOTICE` file packed into the jar, with a check that the built jar has it.
3. Items and liquids, preferred item, the tag adapter.
4. Page and commands in three languages. The 118 element names need translating.
5. `docs/api.md`, wiki, parity rows, in-game checks.

TechnicalCore can start its liquids after step 1: it needs only the ids.

## 8. Tests

- Unknown stays unknown through the API, page, command and file, and never becomes 0.
- Table: atomic numbers 1 to 118 once each, every number has a source, the nine gases are below 0.02 g/cm³, and only arsenic
  boils below its melting point.
- The three levels, in every order of loading; an addon that leaves; an admin value for a missing mod.
- A newer or damaged `materials.json` is handled as the save rules say.
- Preferred item: every order of loading gives the same item, and an admin's choice that is gone falls back.
- Two mods link one item to different materials: the same winner in both loading orders, and a clash on the Health tab.
- A player without the right cannot change anything by page, command or API, and an admin's change through the API is in
  History under their name.
- Every Hytale item id in our list is compared with the ids in the game's files, saved as a test file.

For the owner's test at the end: a recipe that asks for our tag at a workbench, with an iron bar and with a gold bar.

## 9. Decisions (lead, 2026-12-24)

| # | Question | Decision |
|---|---|---|
| 1 | LANL's numbers | Yes, with the full notice in `NOTICE` and in the jar, and LANL named as the source of each value. The nine corrections are allowed as written in section 2 |
| 2 | Version | 0.25.0 with API 2.9.0, on its own branch on top of the hub |
| 3 | Id form | `modId:name` in lower case; water is `controlcore:water` |
| 4 | One list | Yes |
| 5 | Other liquids, minerals and fuels | None until cleared; listed as open work in section 3 |
| 6 | Half-lives and isotopes | With the radiation design |
| 7 | Values for the fantasy metals | Unknown |
| 8 | Tags on Hytale's items while the server loads | Yes, with the fallback in section 4 |
