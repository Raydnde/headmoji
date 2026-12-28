#!/usr/bin/env python3
"""Builds the packs that come with Headmoji (core/src/main/resources/packs) from art.txt and sprites.txt.

Every drawing has to be on Mojang's texture server, since that is where clients load skins from. Drawings that are not there yet
are uploaded through mineskin.org, which needs no account; the hashes are kept in textures.json. No dependencies besides Python 3.

    make_packs.py --sheet sheet.png   only draw a preview of art.txt
    make_packs.py                     upload what is new and write the packs
"""
import hashlib
import json
import struct
import sys
import time
import urllib.error
import urllib.request
import zlib
from pathlib import Path
from typing import NamedTuple

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "core/src/main/resources/packs"
VERSION = 2  # raise when a pack changes, so that /headmoji browse offers the update

# In the order of the menus.
NAMES = {
    "faces": ("Faces", "Smileys for every mood", "smile"),
    "hearts": ("Hearts", "The hearts of the game's HUD", "item/red_dye"),
    "creatures": ("Creatures", "Animals, monsters and other characters", "cat"),
    "symbols": ("Symbols", "Signs and arrows", "yes"),
    "items": ("Items", "Tools, treasure and food", "item/diamond"),
    "effects": ("Effects", "Potion effects", "item/potion"),
}
# Lit, plain and in the shade.
BACKGROUND = {
    "yellow": ((255, 236, 122), (255, 206, 52), (232, 142, 22)), "amber": ((255, 200, 96), (250, 160, 46), (210, 92, 20)),
    "red": ((255, 128, 98), (232, 66, 54), (160, 26, 44)), "orange": ((255, 184, 92), (246, 134, 42), (198, 76, 24)),
    "pumpkin": ((250, 150, 50), (226, 108, 22), (160, 60, 16)), "blue": ((128, 196, 255), (66, 142, 236), (34, 82, 186)),
    "lime": ((206, 236, 118), (150, 204, 66), (84, 146, 44)), "green": ((124, 218, 110), (66, 178, 82), (28, 116, 66)),
    "bone": ((255, 253, 244), (234, 230, 218), (176, 168, 164)), "ice": ((255, 255, 255), (232, 240, 255), (172, 190, 228)),
    "purple": ((198, 140, 246), (150, 90, 212), (94, 46, 152)), "steel": ((210, 220, 230), (160, 172, 186), (98, 110, 130)),
    "brown": ((186, 124, 76), (142, 88, 50), (92, 52, 32)), "tan": ((246, 208, 148), (222, 172, 108), (174, 118, 66)),
    "pink": ((255, 200, 208), (250, 166, 184), (214, 112, 144)),
}
COLOR = {
    "K": (62, 34, 26), "I": (26, 22, 32), "Z": (150, 164, 190), "W": (255, 255, 255), "E": (204, 212, 230),  # dark to white
    "R": (232, 44, 60), "Q": (150, 22, 44), "T": (252, 122, 142), "U": (214, 74, 106), "P": (252, 136, 128), "V": (238, 126, 154), "X": (188, 74, 110),
    "O": (246, 98, 24), "H": (240, 158, 40), "J": (180, 98, 22), "L": (255, 238, 120), "D": (142, 86, 44), "A": (92, 52, 30),
    "G": (92, 200, 80), "F": (36, 128, 58), "C": (92, 232, 244), "S": (176, 226, 255), "B": (64, 160, 246), "N": (34, 92, 200), "M": (186, 84, 226),
}
ROUND = 0.5  # how dark the corners are, which makes a square look round on the dark chat


def read_art():
    packs, pack, background, lines = {}, None, None, [l for l in (HERE / "art.txt").read_text().splitlines() if l and l[0] != "#"]
    i = 0
    while i < len(lines):
        if lines[i].startswith("== "):
            _, pack, background = lines[i].split()
            packs[pack] = {}
            i += 1
            continue
        code, *color = lines[i].split()
        packs[pack][code] = draw(lines[i + 1 : i + 9], color[0] if color else background, pack == "symbols")
        i += 9
    return packs


class Drawing(NamedTuple):
    face: list  # 8x8 colours
    side: tuple  # the colour of the rest of the head, seen in menus


def mix(a, b, share):
    return tuple(round(p + (q - p) * share) for p, q in zip(a, b))


def draw(rows, background, shadow):
    """The background is a ball lit from above left; white signs throw a shadow on it."""
    lit, plain, shade = BACKGROUND[background]
    face = []
    for y, row in enumerate(rows):
        for x, letter in enumerate(row):
            distance = ((x - 2.8) ** 2 + (y - 2.0) ** 2) ** 0.5 / 6.6
            color = mix(lit, plain, min(1, distance / 0.45)) if distance < 0.45 else mix(plain, shade, min(1, (distance - 0.45) / 0.55) ** 1.5)
            if x in (0, 7) and y in (0, 7):
                color = mix((0, 0, 0), shade, ROUND)
            if shadow and letter == "." and y and rows[y - 1][x] != ".":
                color = mix(color, shade, 0.75)
            if letter != ".":
                color = COLOR[letter] if letter.isupper() else mix(color, COLOR[letter.upper()], 0.5)
            face.append(color)
    return Drawing(face, mix(plain, shade, 0.25))


def png(width, height, pixel):
    raw = b"".join(b"\0" + b"".join(bytes(pixel(x, y)) for x in range(width)) for y in range(height))
    chunk = lambda kind, data: struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


def skin(drawing):
    """A skin with this face; everything else has the colour of its sides."""

    def pixel(x, y):
        if 8 <= x < 16 and 8 <= y < 16:
            return (*drawing.face[(y - 8) * 8 + x - 8], 255)
        overlay = y < 16 and x >= 32 or 32 <= y < 48 or y >= 48 and (x < 16 or x >= 48)
        return (0, 0, 0, 0) if overlay else (*drawing.side, 255)

    return png(64, 64, pixel)


def sheet(packs, path):
    faces, scale, columns = [d.face for pack in packs.values() for d in pack.values()], 8, 12
    width, height = columns * 80, -(-len(faces) // columns) * 80

    def pixel(x, y):
        i, fx, fy = y // 80 * columns + x // 80, (x % 80 - 8) // scale, (y % 80 - 8) // scale
        return (*faces[i][fy * 8 + fx], 255) if i < len(faces) and 0 <= fx < 8 and 0 <= fy < 8 else (40, 42, 48, 255)

    Path(path).write_bytes(png(width, height, pixel))


def upload(image):
    boundary = "headmoji-" + hashlib.sha1(image).hexdigest()
    part = lambda head, data: f"--{boundary}\r\nContent-Disposition: form-data; {head}\r\n\r\n".encode() + data + b"\r\n"
    body = part('name="variant"', b"classic") + part('name="visibility"', b"unlisted") + part('name="file"; filename="emoji.png"', image) + f"--{boundary}--\r\n".encode()
    request = urllib.request.Request("https://api.mineskin.org/v2/generate", body,
        {"Content-Type": f"multipart/form-data; boundary={boundary}", "User-Agent": "headmoji-make-packs"})
    for attempt in range(6):
        try:
            with urllib.request.urlopen(request, timeout=90) as response:
                answer = json.load(response)
            time.sleep(answer.get("rateLimit", {}).get("delay", {}).get("millis", 6000) / 1000 + 0.3)
            return answer["skin"]["texture"]["hash"]["skin"]
        except urllib.error.HTTPError as error:
            print("  HTTP", error.code, error.read()[:200].decode(errors="replace"))
            time.sleep(15 * (attempt + 1))
    sys.exit("The upload failed. What is done is kept; run this again later.")


def textures(packs):
    store = HERE / "textures.json"
    known = json.loads(store.read_text()) if store.exists() else {}
    for pack in packs.values():
        for code, drawing in pack.items():
            key = hashlib.sha256(bytes(c for p in [*drawing.face, drawing.side] for c in p)).hexdigest()[:16]
            if key not in known:
                known[key] = upload(skin(drawing))
                store.write_text(json.dumps(known, indent=1) + "\n")
                print("uploaded", code)
            pack[code] = known[key]
    store.write_text(json.dumps({k: v for k, v in known.items() if any(v in p.values() for p in packs.values())}, indent=1) + "\n")


def read_sprites():
    packs = {}
    for line in (HERE / "sprites.txt").read_text().splitlines():
        if line.startswith("== "):
            pack = packs[line[3:]] = {}
        elif line and line[0] != "#":
            code, _, sprite = line.partition(" ")
            pack[code] = sprite.strip() or "item/" + code
    return packs


def main():
    packs = read_art()
    if len(sys.argv) == 3 and sys.argv[1] == "--sheet":
        sheet(packs, sys.argv[2])
        return
    textures(packs)
    packs.update(read_sprites())
    packs = {pack: packs[pack] for pack in NAMES}
    seen, index = {}, []
    for pack, emojis in packs.items():
        name, description, icon = NAMES[pack]
        icon = emojis.get(icon, icon)
        for code in emojis:
            if seen.setdefault(code, pack) != pack:
                sys.exit(f"{code} is in {seen[code]} and {pack}")
        lines = [f"name: {name}", f"description: {description}", f"icon: {icon}", f"version: {VERSION}", f"order: {len(index) + 1}", "restricted: false", "hidden: false", "emojis:"]
        (OUT / f"{pack}.yml").write_text("\n".join(lines + [f"  {code}: {texture}" for code, texture in emojis.items()]) + "\n")
        index.append({"id": pack, "name": name, "description": description, "version": VERSION, "emojis": len(emojis), "icon": icon, "file": f"{pack}.yml"})
    (OUT / "index.json").write_text(json.dumps({"packs": index}, indent=1) + "\n")
    print(", ".join(f"{p['id']} {p['emojis']}" for p in index))


main()
