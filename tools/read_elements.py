"""Reads the element pages of Los Alamos National Laboratory and shows what differs from our table.

The table keeps each value as the page writes it. "fix" names the unit a density is really in where the page's own unit is
wrong; ControlCore converts it and shows the original. NOTICE has the terms.

Usage: py tools/read_elements.py [--write]
"""
import concurrent.futures
import datetime
import html
import pathlib
import re
import sys
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
TABLE = ROOT / "src/main/resources/net/ofatech/controlcore/application/materials/elements.tsv"
BASE = "https://www.lanl.gov/science-engineering/periodic-table/element/"
COLUMNS = ["number", "symbol", "name", "atomic_weight", "density", "fix", "melting_point", "boiling_point", "page", "read"]
GRAMS_PER_LITRE = {"N", "O", "F", "Ne", "Cl", "Ar", "Kr", "Xe", "Rn"}
NAMES = """
Hydrogen Helium Lithium Beryllium Boron Carbon Nitrogen Oxygen Fluorine Neon Sodium Magnesium Aluminum Silicon Phosphorus
Sulfur Chlorine Argon Potassium Calcium Scandium Titanium Vanadium Chromium Manganese Iron Cobalt Nickel Copper Zinc
Gallium Germanium Arsenic Selenium Bromine Krypton Rubidium Strontium Yttrium Zirconium Niobium Molybdenum Technetium
Ruthenium Rhodium Palladium Silver Cadmium Indium Tin Antimony Tellurium Iodine Xenon Cesium Barium Lanthanum Cerium
Praseodymium Neodymium Promethium Samarium Europium Gadolinium Terbium Dysprosium Holmium Erbium Thulium Ytterbium
Lutetium Hafnium Tantalum Tungsten Rhenium Osmium Iridium Platinum Gold Mercury Thallium Lead Bismuth Polonium Astatine
Radon Francium Radium Actinium Thorium Protactinium Uranium Neptunium Plutonium Americium Curium Berkelium Californium
Einsteinium Fermium Mendelevium Nobelium Lawrencium Rutherfordium Dubnium Seaborgium Bohrium Hassium Meitnerium
Darmstadtium Roentgenium Copernicium Nihonium Flerovium Moscovium Livermorium Tennessine Oganesson
""".split()


def element(number, name):
    page = BASE + name.lower()
    request = urllib.request.Request(page, headers={"User-Agent": "Mozilla/5.0"})
    text = urllib.request.urlopen(request, timeout=60).read().decode("utf-8")
    text = re.sub(r"(?s)<script.*?</script>|<style.*?</style>", " ", text)
    text = re.sub(r"<sup[^>]*>.*?</sup>", "^", text)
    text = html.unescape(re.sub(r"<[^>]+>", " ", text)).replace("\u200b", "")
    text = re.sub(r"\s+", " ", text)
    start = text.index("Element Stats")
    symbol, shown = text[:start].split()[-2:]
    if shown != name:
        raise SystemExit(f"{page} is about {shown}")
    stats = text[start:start + 1600]

    def field(pattern):
        found = re.search(pattern, stats)
        if not found:
            raise SystemExit(f"{page} has another layout: {pattern}")
        value = found.group(1).strip()
        return "" if value == "--" else value

    return [
        str(number), symbol, name,
        field(r"Atomic Mass (.+?) (?:Van Der|Atomic Radius|Electronic)"),
        field(r"Density (.+?) Boiling Point"),
        "g/L" if symbol in GRAMS_PER_LITRE else "",
        field(r"Melting Point (.+?) Atomic Atomic"),
        field(r"Boiling Point (.+?) Melting Point"),
        page, datetime.date.today().isoformat(),
    ]


def main():
    with concurrent.futures.ThreadPoolExecutor(8) as pool:
        rows = list(pool.map(element, range(1, len(NAMES) + 1), NAMES))
    old = {}
    if TABLE.exists():
        lines = TABLE.read_text(encoding="utf-8").splitlines()[1:]
        old = {line.split("\t")[0]: line.split("\t") for line in lines}
    changed = 0
    for row in rows:
        before = old.get(row[0], [""] * len(COLUMNS))
        for column, was, now in zip(COLUMNS[:-1], before, row):
            if old and was != now:
                changed += 1
                print(f"{row[2]}, {column}: {was or 'unknown'} -> {now or 'unknown'}")
    print(f"{len(rows)} pages read, {changed} values differ")
    if "--write" in sys.argv[1:]:
        TABLE.parent.mkdir(parents=True, exist_ok=True)
        TABLE.write_text("\n".join("\t".join(row) for row in [COLUMNS, *rows]) + "\n", encoding="utf-8", newline="\n")
        print(f"written: {TABLE}")


main()
