#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Makes the list of places in app/src/main/assets/places from the data of GeoNames (CC BY 4.0).

Usage: place_names.py <allCountries.zip> <cities500.zip> <alternateNamesV2.zip> <output folder>
In Europe every place is taken, down to the hamlet, elsewhere those with more than 500 people.
The files come from https://download.geonames.org/export/dump/. PlaceNames.kt reads the result:

  places.bin     for each place 7 bytes: latitude and longitude as parts of 2^24, and how far the
                 place reaches, in quarters of a kilometre
  names.txt      the names, one to a line, in the same order
  names-xx.txt   the names that are different in that language: "<line number>\t<name>"
"""
import io
import itertools
import math
import sys
import zipfile
from pathlib import Path

LANGUAGES = ["en", "de", "fr", "es", "it", "nl", "pl", "pt"]
# Quarters would hide the town they belong to; the others are not lived in any more or are no places.
LEFT_OUT = {"PPLX", "PPLH", "PPLQ", "PPLW", "PPLCH"}
STEPS = 1 << 24
EUROPE = set(
    "AD AL AT AX BA BE BG CH CY CZ DE DK EE ES FI FO FR GB GG GI GR HR HU IE IM IS IT JE LI LT LU LV "
    "MC ME MK MT NL NO PL PT RO RS SE SI SJ SK SM VA XK".split()
)


def rows(archive, name):
    with zipfile.ZipFile(archive) as z, z.open(name) as f:
        for line in io.TextIOWrapper(f, "utf-8", newline="\n"):
            yield line.rstrip("\r\n").split("\t")


def reach(population):
    """A town of 50,000 reaches some 2 km from its middle, one of 3.5 million 14 km."""
    return min(255, round(4 * 0.0075 * math.sqrt(max(population, 100))))


def main(everything, cities, alternates, out):
    places = []
    everywhere = (r for r in rows(everything, "allCountries.txt") if r[6] == "P" and r[8] in EUROPE)
    larger = (r for r in rows(cities, "cities500.txt") if r[8] not in EUROPE)
    for r in itertools.chain(everywhere, larger):
        if r[7] in LEFT_OUT or not r[1].strip():
            continue
        places.append((float(r[4]), float(r[5]), int(r[0]), r[1].strip(), int(r[14] or 0)))
    places.sort()
    line_of = {p[2]: i for i, p in enumerate(places)}

    best = {language: {} for language in LANGUAGES}
    for r in rows(alternates, "alternateNamesV2.txt"):
        r += [""] * (10 - len(r))
        _, geoname, language, name, preferred, _short, colloquial, historic, _since, until = r[:10]
        if language not in best or colloquial == "1" or historic == "1" or until or not name.strip():
            continue
        line = line_of.get(int(geoname))
        if line is None:
            continue
        rank = 0 if preferred == "1" else 1
        known = best[language].get(line)
        # Of several equal ones the name the place already has, else the one entered first.
        if name == places[line][3]:
            rank -= 0.5
        if known is None or rank < known[0]:
            best[language][line] = (rank, name.strip())

    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    packed = bytearray()
    for latitude, longitude, _, _, population in places:
        packed += min(STEPS - 1, int((latitude + 90) / 180 * STEPS)).to_bytes(3, "big")
        packed += min(STEPS - 1, int((longitude + 180) / 360 * STEPS)).to_bytes(3, "big")
        packed.append(reach(population))
    (out / "places.bin").write_bytes(packed)
    (out / "names.txt").write_text("".join(p[3] + "\n" for p in places), "utf-8")
    for language, names in best.items():
        lines = [f"{i}\t{name}\n" for i, (_, name) in sorted(names.items()) if name != places[i][3]]
        (out / f"names-{language}.txt").write_text("".join(lines), "utf-8")
        print(language, len(lines))
    print(len(places), "places")


if __name__ == "__main__":
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    main(*sys.argv[1:])
