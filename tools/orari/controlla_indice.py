"""L'indice nuovo degli orari è almeno buono come quello pubblicato? Prima di sostituirlo.

Uso: python3 -I controlla_indice.py <orario.bin nuovo> <orario.bin di prima, può mancare>

Esce con errore se il file nuovo non si legge, se manca una ferrovia che c'era o se una (o tutte insieme) nei prossimi 14 giorni ha
meno della metà delle corse di prima. Se una ferrovia chiude davvero, si toglie da pack.json: quello che lì non c'è non si controlla.
Le stazioni senza posto, due fermate di seguito nella stessa stazione e i treni che dovrebbero volare si scrivono come avvisi.
"""
import datetime
import json
import math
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


def stranezze(percorso):
    """Quello che in un orario giusto non c'è: [avviso]."""
    b = open(percorso, "rb").read()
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
    pack = [stringhe[struct.unpack_from("<I", b, p + 17 * i)[0]] for i in range(n)]
    p += 17 * n
    n, = struct.unpack_from("<I", b, p)
    p += 4
    nodi = [struct.unpack_from("<IIiiB", b, p + 17 * i) for i in range(n)]
    p += 17 * n
    servizi, larghezza = struct.unpack_from("<IH", b, p)
    p += 6 + servizi * larghezza
    n, = struct.unpack_from("<I", b, p)
    p += 4
    corse = [struct.unpack_from("<IBBiIIIH", b, p + 24 * i) for i in range(n)]
    p += 24 * n
    n, = struct.unpack_from("<I", b, p)
    p += 4
    nodo, arrivo, partenza = (struct.unpack_from(f"<{n}H", b, p + 2 * n * i) for i in range(3))

    def nome(i):
        return stringhe[nodi[i][1]]

    def km(x, y):
        (_, _, la, lo, _), (_, _, la2, lo2, _) = nodi[x], nodi[y]
        return math.hypot((la - la2) * 111.2e-6, (lo - lo2) * 111.3e-6 * math.cos(math.radians(la / 1e6)))
    senza, doppie, veloci = {}, {}, {}
    for _, quale, _, numero, sigla, _, prima, quante in corse:
        for i in range(prima, prima + quante):
            if nodi[nodo[i]][2:4] == (0, 0):
                senza[nodo[i]] = senza.get(nodo[i], 0) + 1
        for i in range(prima, prima + quante - 1):
            x, y = nodo[i], nodo[i + 1]
            if x == y:
                doppie[x] = doppie.get(x, 0) + 1
            elif (0, 0) not in (nodi[x][2:4], nodi[y][2:4]):
                d = km(x, y)
                # Le ore sono al minuto: un minuto di scarto ci sta. In linea d'aria nessun treno in Italia va oltre i 300.
                minuti = arrivo[i + 1] - partenza[i]
                if d > 1.5 and minuti <= 0 or d > 3 and minuti >= 0 and d / (minuti + 1) * 60 > 300:
                    veloci.setdefault((pack[quale], x, y), f"{stringhe[sigla]} {numero}: {nome(x)} – {nome(y)}, {d:.1f} km in {minuti} minuti")
    avvisi = []
    if senza:
        avvisi.append("stazioni senza posto: " + ", ".join(f"{nome(i)} ({n} corse)" for i, n in sorted(senza.items(), key=lambda v: -v[1])))
    if doppie:
        avvisi.append("due fermate di seguito nella stessa stazione: " + ", ".join(f"{nome(i)} ({n} corse)" for i, n in sorted(doppie.items(), key=lambda v: -v[1])))
    if veloci:
        avvisi.append(f"tratti troppo veloci: {len(veloci)}; " + "; ".join(list(veloci.values())[:15]))
    return avvisi


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    oggi = (datetime.date.today() - datetime.date(1970, 1, 1)).days
    giorni = range(oggi, oggi + 14)
    nuovo = corse_per_pack(sys.argv[1], giorni)
    try:
        for a in stranezze(sys.argv[1]):
            print("::warning::" + a)
    except Exception as e:  # noqa: BLE001 - sono solo avvisi: un orario buono si pubblica lo stesso
        print(f"::warning::i controlli sulle stranezze non sono riusciti: {type(e).__name__} {e}")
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
