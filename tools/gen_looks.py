"""Writes the looks Grimoire, Blood Moon and Azure: a Kit.ui, its sprites in grey and their colour table each.

The pixel art is the sprite kit of SupernaturalBloodlines (same owner, MIT); that repository is only read.
Names, styles and the "on:" lists come from looks/Slate/Kit.ui, so a look never lacks a name that Slate has.
Every text colour is moved towards the look's ink until it reads at 4.6:1 on everything it is read on.

Usage: py tools/gen_looks.py [path to the kit folder of SupernaturalBloodlines]
Needs Pillow.
"""
import pathlib
import re
import sys

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
LOOKS = ROOT / "src/main/resources/looks"
SOURCE = (
    ROOT.parent.parent
    / "SupernaturalBloodlines-MinecraftMod/src/main/resources/assets/supernaturalbloodlines/textures/gui/sprites/kit"
)
CONTROLS = "// Hytale's own controls"
FLOOR = 4.6

# name in the kit: sprite, UI pixels per texel, border in texels. Buttons are as low as 26 pixels, so they use 2.
SPRITES = {
    "Inset": ("inset", 3, 3),
    "Toast": ("panel", 3, 6),
    "Warning": ("inset", 3, 3),
    "ButtonNormal": ("button_normal", 2, 6),
    "ButtonHover": ("button_hover", 2, 6),
    "ButtonPressed": ("button_pressed", 2, 6),
    "ButtonDisabled": ("button_disabled", 2, 6),
    "PrimaryNormal": ("button_primary_normal", 2, 6),
    "PrimaryHover": ("button_primary_hover", 2, 6),
    "PrimaryPressed": ("button_primary_pressed", 2, 6),
}

KITS = {
    "Grimoire": {
        "source": "grimoire",
        "inks": ("#2A1A10", "#F5ECCF"),
        "surfaces": {
            "Panel": "#DCCD9E", "Body": "#E9DDB8", "Well": "#CBB985", "Banner": "#D8C896", "WarnBanner": "#EADFAE",
            "Edge": "#4A1717", "Line": "#CBB985", "HeadingLine": "#7A1218", "BannerMark": "#7A1218",
            "Tab": "#D8C896", "Hover": "#EADFAE", "Chosen": "#C6B27C", "BadgeRolledBack": "#C6B27C",
        },
        "texts": {
            "Title": "#7A1218", "Ink": "#2A1A10", "Soft": "#2A1A10", "Muted": "#6A5236", "Faint": "#6A5236",
            "Accent": "#7A1218", "HeadingInk": "#7A1218", "DetailInk": "#2A1A10", "WarningInk": "#2A1A10",
            "Warn": "#A8282C", "ProblemInk": "#A8282C", "BannedInk": "#A8282C", "ListInk": "#2A1A10",
            "CardRed": "#A8282C", "CardGold": "#7A5410", "CardGreen": "#3F6E3C", "CardBlue": "#2F5D8A",
            "CardViolet": "#5A4A8A",
        },
    },
    "BloodMoon": {
        "source": "bloodmoon",
        "inks": ("#07040A", "#FFF1EA"),
        "surfaces": {
            "Panel": "#10060A", "Body": "#1D0B13", "Well": "#07040A", "Banner": "#2E1620", "WarnBanner": "#4A1012",
            "Edge": "#94536A", "Line": "#5E2A38", "HeadingLine": "#5E2A38", "BannerMark": "#FFD36B",
            "Tab": "#22111A", "Hover": "#2E1620", "Chosen": "#5E2A38", "BadgeRolledBack": "#5E2A38",
        },
        "texts": {
            "Title": "#FFD36B", "Ink": "#FFF1EA", "Soft": "#FFF1EA", "Muted": "#C9A7A5", "Faint": "#C9A7A5",
            "Accent": "#FFD36B", "HeadingInk": "#FFD36B", "DetailInk": "#FFF1EA", "WarningInk": "#FFF1EA",
            "ListInk": "#FFF1EA",
        },
    },
    "Azure": {
        # The folder still has the name this look had there; it must not reach ControlCore's jar.
        "source": "tensura",
        "inks": ("#06222A", "#E6F3FB"),
        "surfaces": {
            "Panel": "#0A1827", "Body": "#12293F", "Well": "#06121F", "Banner": "#17374E", "WarnBanner": "#3A2A1C",
            "Edge": "#4A87A8", "Line": "#2A5370", "HeadingLine": "#2A5370", "BannerMark": "#3FD0D6",
            "Tab": "#0F2338", "Hover": "#17374E", "Chosen": "#1B3C57", "BadgeRolledBack": "#1B3C57",
        },
        "texts": {
            "Title": "#3FD0D6", "Ink": "#E6F3FB", "Soft": "#E6F3FB", "Muted": "#8FB2C4", "Faint": "#8FB2C4",
            "Accent": "#3FD0D6", "HeadingInk": "#3FD0D6", "DetailInk": "#E6F3FB", "WarningInk": "#E6F3FB",
            "ListInk": "#E6F3FB",
        },
    },
}

# Slate's white on this gold is hard to read; the other badges are the same in every look.
BADGE_OP = "#775A1A"

STYLES = """
@ButtonInk = {ButtonInk}; // on: ButtonNormal, ButtonHover, ButtonPressed
@ButtonOffInk = {ButtonOffInk}; // on: ButtonDisabled
@PrimaryInk = {PrimaryInk}; // on: PrimaryNormal
@PrimaryPressedInk = {PrimaryPressedInk}; // on: PrimaryPressed
@PrimaryHoverInk = {PrimaryHoverInk}; // on: PrimaryHover
@FieldInk = {FieldInk}; // on: Inset
@FieldHintInk = {FieldHintInk}; // on: Inset
@EntryInk = {EntryInk}; // on: Inset, Hover, Chosen

@ButtonLabel = LabelStyle(...$C.@SmallSecondaryButtonLabelStyle, TextColor: @ButtonInk);
@ButtonOffLabel = LabelStyle(...$C.@SmallSecondaryButtonLabelStyle, TextColor: @ButtonOffInk);
@PrimaryLabel = LabelStyle(...$C.@DefaultButtonLabelStyle, TextColor: @PrimaryInk);
@PrimaryOffLabel = LabelStyle(...$C.@DefaultButtonLabelStyle, TextColor: @ButtonOffInk);
@SmallPrimaryLabel = LabelStyle(...$C.@SmallSecondaryButtonLabelStyle, TextColor: @PrimaryInk);
@PrimaryHoverLabel = LabelStyle(...$C.@DefaultButtonLabelStyle, TextColor: @PrimaryHoverInk);
@SmallPrimaryHoverLabel = LabelStyle(...$C.@SmallSecondaryButtonLabelStyle, TextColor: @PrimaryHoverInk);
@PrimaryPressedLabel = LabelStyle(...$C.@DefaultButtonLabelStyle, TextColor: @PrimaryPressedInk);
@SmallPrimaryPressedLabel = LabelStyle(...$C.@SmallSecondaryButtonLabelStyle, TextColor: @PrimaryPressedInk);

@TertiaryButton = TextButtonStyle(
  Default: (Background: @ButtonNormal, LabelStyle: @ButtonLabel),
  Hovered: (Background: @ButtonHover, LabelStyle: @ButtonLabel),
  Pressed: (Background: @ButtonPressed, LabelStyle: @ButtonLabel),
  Disabled: (Background: @ButtonDisabled, LabelStyle: @ButtonOffLabel),
  Sounds: $C.@ButtonSounds
);

@SecondaryButton = TextButtonStyle(
  Default: (Background: @PrimaryNormal, LabelStyle: @SmallPrimaryLabel),
  Hovered: (Background: @PrimaryHover, LabelStyle: @SmallPrimaryHoverLabel),
  Pressed: (Background: @PrimaryPressed, LabelStyle: @SmallPrimaryPressedLabel),
  Disabled: (Background: @ButtonDisabled, LabelStyle: @ButtonOffLabel),
  Sounds: $C.@ButtonSounds
);

@PrimaryButton = TextButtonStyle(
  Default: (Background: @PrimaryNormal, LabelStyle: @PrimaryLabel),
  Hovered: (Background: @PrimaryHover, LabelStyle: @PrimaryHoverLabel),
  Pressed: (Background: @PrimaryPressed, LabelStyle: @PrimaryPressedLabel),
  Disabled: (Background: @ButtonDisabled, LabelStyle: @PrimaryOffLabel),
  Sounds: $C.@ButtonSounds
);

@FieldBackground = @Inset;
@FieldStyle = InputFieldStyle(TextColor: @FieldInk);
@FieldHintStyle = InputFieldStyle(TextColor: @FieldHintInk);

@EntryLabel = LabelStyle(...$C.@DefaultDropdownBoxEntryLabelStyle, TextColor: @EntryInk);
@EntryLabelOn = LabelStyle(...$C.@DefaultDropdownBoxEntryLabelStyle, TextColor: @EntryInk, RenderBold: true);

@DropdownStyle = DropdownBoxStyle(
  ...$C.@DefaultDropdownBoxStyle,
  DefaultBackground: @ButtonNormal,
  HoveredBackground: @ButtonHover,
  PressedBackground: @ButtonPressed,
  DefaultArrowTexturePath: "caret.png",
  HoveredArrowTexturePath: "caret.png",
  PressedArrowTexturePath: "caret.png",
  LabelStyle: LabelStyle(...$C.@DefaultDropdownBoxLabelStyle, TextColor: @ButtonInk),
  EntryLabelStyle: @EntryLabel,
  NoItemsLabelStyle: @EntryLabel,
  SelectedEntryLabelStyle: @EntryLabelOn,
  PanelBackground: @Inset,
  HoveredEntryBackground: (Color: @Hover),
  PressedEntryBackground: (Color: @Chosen),
  PanelScrollbarStyle: @ScrollStyle
);

@CheckFrame = @Inset;
@CheckStyle = CheckBoxStyle(
  ...$C.@DefaultCheckBoxStyle,
  Checked: (
    DefaultBackground: (TexturePath: "check.png"),
    HoveredBackground: (TexturePath: "check.png"),
    PressedBackground: (TexturePath: "check.png")
  )
);

@SliderLook = SliderStyle(...$C.@DefaultSliderStyle, Background: (Color: @Edge));

// The colour picker keeps Hytale's dark panel: its fields are half clear and need it.
@PickerStyle = $C.@DefaultColorPickerDropdownBoxStyle;
"""

SCROLL = """
@ScrollStyle = ScrollbarStyle(
  Spacing: 6,
  Size: 6,
  Background: (Color: @Well),
  Handle: (Color: @Edge),
  HoveredHandle: (Color: @Accent),
  DraggedHandle: (Color: @Accent)
);
"""


def rgb(colour):
    return tuple(int(colour[i:i + 2], 16) for i in (1, 3, 5))


def hexed(colour):
    return "#%02X%02X%02X" % tuple(colour[:3])


def contrast(one, other):
    def luminance(colour):
        parts = [v / 255 for v in rgb(colour)]
        r, g, b = (p / 12.92 if p <= 0.04045 else ((p + 0.055) / 1.055) ** 2.4 for p in parts)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b

    high, low = sorted((luminance(one), luminance(other)), reverse=True)
    return (high + 0.05) / (low + 0.05)


def readable(what, colour, inks, surfaces):
    """The colour itself, or the first step from it towards one of the inks that reads on every surface."""
    for step in range(21):
        for ink in inks:
            mixed = hexed([round(c + (i - c) * step / 20) for c, i in zip(rgb(colour), rgb(ink))])
            if all(contrast(mixed, surface) >= FLOOR for surface in surfaces):
                return mixed
    raise SystemExit(f"{what}: no colour from {colour} reads on {surfaces}")


def save_grey(path, image, table):
    """Writes the picture as pure grey art and adds what each grey stands for to the look's table.

    A grey is the pixel's lightness, stretched so that the brightest visible one is white.
    ControlCore paints the colours back when the server starts.
    """
    def lightness(p):
        return 0.2126 * p[0] + 0.7152 * p[1] + 0.0722 * p[2]

    pixels = list(image.convert("RGBA").getdata())
    top = max(lightness(p) for p in pixels if p[3]) or 1
    greys, colours = [], {}
    for pixel in pixels:
        level, alpha = min(255, round(lightness(pixel) * 255 / top)), pixel[3]
        if colours.setdefault((level, alpha), pixel[:3]) != pixel[:3]:
            raise SystemExit(f"{path.name}: two colours share the grey {level}; they could not be told apart")
        greys.append((level, level, level, alpha))
    grey = Image.new("RGBA", image.size)
    grey.putdata(greys)
    grey.save(path)
    entries = (f"{level:02x}{alpha:02x}:{hexed(colour)[1:]}" for (level, alpha), colour in sorted(colours.items()))
    table[path.name] = " ".join(entries)


def drawn(path, size, colour, points, table, width=0):
    image = Image.new("RGBA", size)
    pen = ImageDraw.Draw(image)
    if width:
        pen.line(points, fill=colour, width=width, joint="curve")
    else:
        pen.polygon(points, fill=colour)
    save_grey(path, image, table)


def write_look(folder, look, source, slate):
    out = LOOKS / folder
    out.mkdir(parents=True, exist_ok=True)
    fills, patches, table = {}, {}, {}
    for name, (sprite, texel, border) in SPRITES.items():
        image = Image.open(source / look["source"] / f"{sprite}.png").convert("RGBA")
        middle = image.getpixel((image.width // 2, image.height // 2))
        if middle[3] != 255:
            raise SystemExit(f"{folder}/{sprite}: its middle is see-through, so text on it cannot be checked")
        scale = texel * 2  # written as @2x
        image = image.resize((image.width * scale, image.height * scale), Image.NEAREST)
        save_grey(out / f"{sprite}@2x.png", image, table)
        fills[name] = hexed(middle)
        patches[name] = f'@{name} = PatchStyle(TexturePath: "{sprite}.png", Border: {texel * border}); // fill: {hexed(middle)}'

    text_line = re.compile(r"@(\w+) = (#[0-9a-fA-F]{6}); // on: (.+)")
    colour_line = re.compile(r"@(\w+) = (#[0-9a-fA-F]{6});")
    head, _ = slate.split(CONTROLS)
    lines = head.split("\n")
    surfaces = {m[1]: m[2] for m in map(colour_line.fullmatch, lines) if m}
    surfaces.update(look["surfaces"], BadgeOp=BADGE_OP)
    surfaces.update(fills)

    def text(name, colour, on):
        known = [surfaces[s.strip()] for s in on.split(",") if s.strip() != "HytaleWindow"]
        return readable(f"{folder}: {name}", colour, look["inks"], known)

    kit = []
    for line in lines:
        written, plain = text_line.fullmatch(line), colour_line.fullmatch(line)
        if line.startswith("// Slate:"):
            kit.append(f"// {folder}: written by tools/gen_looks.py from Slate's kit. Change it there.")
        elif written:
            name, colour, on = written.groups()
            kit.append(f"@{name} = {text(name, look['texts'].get(name, colour), on)}; // on: {on}")
        elif plain:
            kit.append(patches.pop(plain[1], None) or f"@{plain[1]} = {surfaces[plain[1]]};")
        else:
            kit.append(line)
    light = look["inks"][1]
    ink = look["texts"]["Ink"]
    colours = {
        "ButtonInk": text("ButtonInk", ink, "ButtonNormal, ButtonHover, ButtonPressed"),
        "ButtonOffInk": text("ButtonOffInk", look["texts"]["Muted"], "ButtonDisabled"),
        "PrimaryInk": text("PrimaryInk", light, "PrimaryNormal"),
        "PrimaryPressedInk": text("PrimaryPressedInk", light, "PrimaryPressed"),
        "PrimaryHoverInk": text("PrimaryHoverInk", light, "PrimaryHover"),
        "FieldInk": text("FieldInk", ink, "Inset"),
        "FieldHintInk": text("FieldHintInk", look["texts"]["Muted"], "Inset"),
        "EntryInk": text("EntryInk", ink, "Inset, Hover, Chosen"),
    }
    controls = re.sub(r"\{(\w+)\}", lambda name: colours[name[1]], STYLES)
    if folder == "Grimoire":
        kit.insert(next(i for i, line in enumerate(kit) if line.startswith("// Grimoire:")) + 1, '\n@Diamond = PatchStyle(TexturePath: "diamond.png");')
    body = "\n".join(kit) + CONTROLS + ", in this look's colours.\n\n" + "\n".join(patches.values()) + "\n" + SCROLL + controls
    (out / "Kit.ui").write_text(body, encoding="utf-8", newline="\n")
    drawn(out / "caret@2x.png", (26, 36), colours["ButtonInk"], [(5, 14), (21, 14), (13, 24)], table)
    drawn(out / "check@2x.png", (36, 36), colours["FieldInk"], [(7, 19), (15, 27), (29, 9)], table, width=6)
    if folder == "Grimoire":
        drawn(out / "diamond@2x.png", (22, 22), "#B78A3B", [(11, 0), (21, 11), (11, 21), (0, 11)], table)
    lines = "".join(f"{name}={table[name]}\n" for name in sorted(table))
    (out / "colours.properties").write_text(
        "# Written by tools/gen_looks.py: the colour behind each grey (level, alpha) of each picture.\n" + lines,
        encoding="utf-8", newline="\n")
    print(folder, "written")


def main():
    source = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else SOURCE
    slate = (LOOKS / "Slate/Kit.ui").read_text(encoding="utf-8")
    for folder, look in KITS.items():
        write_look(folder, look, source, slate)


if __name__ == "__main__":
    main()
