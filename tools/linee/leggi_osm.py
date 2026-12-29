#!/usr/bin/env python3
"""Dai file di osmium a due elenchi piccoli: i binari (nodi e vie con le etichette che servono) e i laghi (nome e contorno)."""
import gzip
import json
import math
import re
import sys

ETICHETTE = {"railway", "construction", "usage", "service", "tunnel", "highspeed", "maxspeed", "gauge", "name", "bridge", "layer", "electrified"}


def testo(v):
    """OPL scrive i caratteri speciali come %xx% (codice in esadecimale)."""
    return re.sub(r"%([0-9a-fA-F]+)%", lambda m: chr(int(m.group(1), 16)), v)


def binari(ingresso, uscita):
    nodi, vie = {}, []
    with open(ingresso, encoding="utf-8") as f:
        for riga in f:
            campi = riga.rstrip("\n").split(" ")
            if riga[0] == "n":
                x = y = None
                for c in campi[1:]:
                    if c[:1] == "x" and len(c) > 1:
                        x = c[1:]
                    elif c[:1] == "y" and len(c) > 1:
                        y = c[1:]
                if x and y:
                    nodi[int(campi[0][1:])] = (round(float(x), 6), round(float(y), 6))
            elif riga[0] == "w":
                tag, rif = {}, []
                for c in campi[1:]:
                    if c[:1] == "T" and len(c) > 1:
                        for kv in c[1:].split(","):
                            k, _, v = kv.partition("=")
                            if k in ETICHETTE:
                                tag[k] = testo(v)
                    elif c[:1] == "N" and len(c) > 1:
                        rif = [int(p.split("x")[0][1:]) for p in c[1:].split(",")]
                if tag.get("railway") in ("construction", "disused") and tag.get("construction", "rail") in ("rail", "narrow_gauge", "light_rail") and len(rif) > 1:
                    # Un pezzo segnato chiuso o in costruzione, dove però i treni dell'orario passano: si usa solo se non c'è altro.
                    tag["service"] = "chiuso"
                    vie.append((tag, rif))
                elif tag.get("railway") in ("rail", "narrow_gauge", "light_rail", "subway") and len(rif) > 1:
                    vie.append((tag, rif))
    usati = sorted({n for _, r in vie for n in r if n in nodi})
    posto = {n: i for i, n in enumerate(usati)}
    dati = {
        "nodi": [nodi[n] for n in usati],
        "vie": [[t, [posto[n] for n in r if n in posto]] for t, r in vie],
    }
    with gzip.open(uscita, "wt", encoding="utf-8") as f:
        json.dump(dati, f, separators=(",", ":"), ensure_ascii=False)
    print(f"binari: {len(vie)} vie, {len(usati)} nodi")


def area(anello):
    """Chilometri quadrati, sul piano: per un lago basta."""
    k = math.cos(math.radians(anello[0][1]))
    s = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(anello, anello[1:]))
    return abs(s) / 2 * k * 111.32 * 110.57


def laghi(ingresso, uscita):
    fuori = []
    with open(ingresso, encoding="utf-8") as f:
        for riga in f:
            if '"name"' not in riga:
                continue
            o = json.loads(riga)
            p = o.get("properties") or {}
            nome = p.get("name")
            if not nome or p.get("water") in ("river", "canal", "stream", "pond", "wastewater", "basin", "ditch", "lock", "moat", "fish_pass", "stream_pool", "rapids"):
                continue
            g = o["geometry"]
            poligoni = [g["coordinates"]] if g["type"] == "Polygon" else g["coordinates"] if g["type"] == "MultiPolygon" else []
            grandi = [q[0] for q in poligoni if q and area(q[0]) >= 0.25]
            if grandi and re.search(r"\b(fiume|torrente|canale|naviglio)\b", nome, re.I) is None:
                fuori.append({"nome": nome, "area": round(sum(area(a) for a in grandi), 2), "anelli": [[[round(x, 5), round(y, 5)] for x, y in a] for a in grandi]})
    with gzip.open(uscita, "wt", encoding="utf-8") as f:
        json.dump(fuori, f, separators=(",", ":"), ensure_ascii=False)
    print(f"laghi: {len(fuori)}; i più grandi: " + ", ".join(x["nome"] for x in sorted(fuori, key=lambda x: -x["area"])[:12]))


if __name__ == "__main__":
    {"binari": binari, "laghi": laghi}[sys.argv[1]](sys.argv[2], sys.argv[3])
