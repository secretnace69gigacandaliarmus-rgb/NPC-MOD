#!/usr/bin/env python3
"""Erzeugt die Testwelten (Strukturdateien) fuer die automatischen NPC-Tests.

Ausgabe: src/main/resources/data/npcmod/structures/*.nbt
"""
import gzip
import io
import os
import struct

DATA_VERSION = 3465  # Minecraft 1.20.1

TAG_END, TAG_INT, TAG_STRING, TAG_LIST, TAG_COMPOUND = 0, 3, 8, 9, 10


def w_str(buf, s):
    b = s.encode("utf-8")
    buf.write(struct.pack(">H", len(b)))
    buf.write(b)


def w_payload(buf, tag, value):
    if tag == TAG_INT:
        buf.write(struct.pack(">i", value))
    elif tag == TAG_STRING:
        w_str(buf, value)
    elif tag == TAG_LIST:
        elem_tag, items = value
        buf.write(struct.pack(">b", elem_tag if items else TAG_END))
        buf.write(struct.pack(">i", len(items)))
        for it in items:
            w_payload(buf, elem_tag, it)
    elif tag == TAG_COMPOUND:
        for name, (t, v) in value.items():
            buf.write(struct.pack(">b", t))
            w_str(buf, name)
            w_payload(buf, t, v)
        buf.write(struct.pack(">b", TAG_END))
    else:
        raise ValueError(tag)


def write_structure(path, size, blocks):
    """blocks: dict (x,y,z) -> block name"""
    palette = []
    index = {}
    entries = []
    for (x, y, z), name in sorted(blocks.items()):
        if name not in index:
            index[name] = len(palette)
            entry = {"Name": (TAG_STRING, name.split("[")[0])}
            if "[" in name:
                props = name[name.index("[") + 1:name.rindex("]")]
                entry["Properties"] = (TAG_COMPOUND, {k: (TAG_STRING, v) for k, v in (kv.split("=") for kv in props.split(","))})
            palette.append(entry)
        entries.append({
            "pos": (TAG_LIST, (TAG_INT, [x, y, z])),
            "state": (TAG_INT, index[name]),
        })
    root = {
        "DataVersion": (TAG_INT, DATA_VERSION),
        "size": (TAG_LIST, (TAG_INT, list(size))),
        "palette": (TAG_LIST, (TAG_COMPOUND, palette)),
        "blocks": (TAG_LIST, (TAG_COMPOUND, entries)),
        "entities": (TAG_LIST, (TAG_COMPOUND, [])),
    }
    buf = io.BytesIO()
    buf.write(struct.pack(">b", TAG_COMPOUND))
    w_str(buf, "")
    w_payload(buf, TAG_COMPOUND, root)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with gzip.open(path, "wb") as f:
        f.write(buf.getvalue())
    print(f"{path}: {len(entries)} Bloecke, Groesse {size}")


STONE = "minecraft:stone"

def layer(blocks, sx, sz, y, name):
    for x in range(sx):
        for z in range(sz):
            blocks[(x, y, z)] = name


def main():
    root = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "data", "npcmod", "structures")

    # flat: Stein + Gras, NPC steht auf y = 3 (Schicht L liegt bei y = L + 1)
    b = {}
    layer(b, 20, 20, 0, "minecraft:stone")
    layer(b, 20, 20, 1, "minecraft:grass_block")
    write_structure(os.path.join(root, "flat.nbt"), (20, 12, 20), b)

    # field: grosses Feld (Stein, Erde, Gras), damit der NPC selbst einen Bauplatz findet; NPC steht auf y = 6
    b = {}
    for y in range(0, 3):
        layer(b, 36, 36, y, "minecraft:stone")
    layer(b, 36, 36, 3, "minecraft:dirt")
    layer(b, 36, 36, 4, "minecraft:grass_block")
    write_structure(os.path.join(root, "field.nbt"), (36, 16, 36), b)

    # mine: 17 Schichten Stein, darueber Erde und Gras, NPC steht auf y = 20
    b = {}
    for y in range(0, 17):
        layer(b, 16, 16, y, "minecraft:stone")
    layer(b, 16, 16, 17, "minecraft:dirt")
    layer(b, 16, 16, 18, "minecraft:grass_block")
    write_structure(os.path.join(root, "mine.nbt"), (16, 24, 16), b)


if __name__ == "__main__":
    main()
