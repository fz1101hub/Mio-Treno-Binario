"""L'indice nuovo degli orari è almeno buono come quello pubblicato? Prima di sostituirlo.

Uso: python3 -I controlla_indice.py <orario.bin nuovo> <orario.bin di prima, può mancare>

Esce con errore se il file nuovo non si legge, se manca una ferrovia che c'era o se una (o tutte insieme) nei prossimi 14 giorni ha
meno della metà delle corse di prima. Se una ferrovia chiude davvero, si toglie da pack.json: quello che lì non c'è non si controlla.
"""
import datetime
import json
import os
import struct
import sys

QUI = os.path.dirname(os.path.abspath(__file__))


def corse_per_pack(percorso, giorni):
    """{id del pack: corse in [giorni]} da un indice MTO2 (il formato è descritto in Orario.kt)."""
    b = open(percorso, "rb").read()
    if b[:4] != b"MTO2":
        raise ValueError("non è un indice MTO2")
    primo, quanti = struct.unpack_from("<iH", b, 4)
    p = 10
    n, = struct.unpack_from("<I", b, p)
    p += 4
    stringhe = []
    for _ in range(n):
        l, = struct.unpack_from("<H", b, p)
        stringhe.append(b[p + 2:p + 2 + l].decode("utf-8"))
        p += 2 + l
    n, = struct.unpack_from("<H", b, p)
    p += 2
    pack = []
    for _ in range(n):
        pack.append(stringhe[struct.unpack_from("<I", b, p)[0]])
        p += 17
    n, = struct.unpack_from("<I", b, p)
    p += 4 + 17 * n
    servizi, larghezza = struct.unpack_from("<IH", b, p)
    p += 6
    bit = [int.from_bytes(b[p + i * larghezza:p + (i + 1) * larghezza], "little") for i in range(servizi)]
    p += servizi * larghezza
    maschera = sum(1 << g - primo for g in giorni if 0 <= g - primo < quanti)
    n, = struct.unpack_from("<I", b, p)
    p += 4
    conto = dict.fromkeys(pack, 0)
    for i in range(n):
        servizio, quale = struct.unpack_from("<IB", b, p + i * 24)
        conto[pack[quale]] += bin(bit[servizio] & maschera).count("1")
    return conto


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    oggi = (datetime.date.today() - datetime.date(1970, 1, 1)).days
    giorni = range(oggi, oggi + 14)
    nuovo = corse_per_pack(sys.argv[1], giorni)
    if not os.path.exists(sys.argv[2]):
        print("controllo: nessun indice di prima")
        return
    try:
        prima = corse_per_pack(sys.argv[2], giorni)
    except (ValueError, struct.error, IndexError):
        print("controllo: l'indice di prima ha un altro formato")
        return
    attesi = {p["id"] for p in json.load(open(os.path.join(QUI, "pack.json"), encoding="utf-8"))["pack"]}
    male = [f"{p}: {nuovo.get(p, 0)} corse in 14 giorni, prima {c}" for p, c in prima.items() if p in attesi and c > 20 and nuovo.get(p, 0) < c * 0.5]
    if sum(nuovo.values()) < sum(prima.values()) * 0.7:
        male.append(f"in tutto {sum(nuovo.values())} corse, prima {sum(prima.values())}")
    for m in male:
        print("::error::" + m)
    if male:
        raise SystemExit("l'indice nuovo è peggiore di quello pubblicato: resta quello di prima")
    print(f"controllo: {sum(nuovo.values())} corse nei prossimi 14 giorni, prima {sum(prima.values())}")


if __name__ == "__main__":
    main()
