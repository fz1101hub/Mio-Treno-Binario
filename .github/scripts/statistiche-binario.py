#!/usr/bin/env python3
"""Converte le statistiche di puntualità di Binario (stats_v1.json.gz) nel file compatto di Mio Treno.

Uso: statistiche-binario.py <stats_v1.json.gz> <uscita.tsv>

Il file di Binario (schema binario-punctuality-v1) ha, per ogni treno visto negli ultimi 30 giorni, le fermate con
campioni, ritardo medio, conteggi cumulativi per fasce (0, 2, 5, 10, 15, 20, 30, 60 minuti), soppressioni e binario
solito. Mio Treno ne tiene solo quello che mostra, in righe di testo che l'app legge senza decomprimere:

    # binario-punctuality-v1<TAB>inizio<TAB>fine<TAB>fonte
    numero<TAB>origine<TAB>categoria<TAB>giorni<TAB>cancellati<TAB>fermata;fermata;...

e ogni fermata è codice|campioni|ritardo medio|conteggi cumulativi per fascia (8, separati da virgole)|soppressioni|
binario solito|volte su quel binario.
"""
import gzip
import json
import sys

FASCE = [0, 2, 5, 10, 15, 20, 30, 60]


def pulito(testo):
    return str(testo).replace("\t", " ").replace("\n", " ").replace("|", "/").replace(";", ",")


def main(ingresso, uscita):
    with gzip.open(ingresso, "rb") as f:
        dati = json.loads(f.read().decode("utf-8"))
    if dati.get("schema") != "binario-punctuality-v1" or dati.get("buckets") != FASCE:
        sys.exit("schema delle statistiche di Binario diverso da quello atteso")
    righe = ["# " + "\t".join([dati["schema"], dati["windowStart"], dati["windowEnd"], pulito(dati.get("source", ""))])]
    for t in dati["trains"]:
        fermate = []
        for s in t["s"]:
            codice, campioni, media, cumulativi, soppressi = s[0], s[1], s[2], s[3], s[4]
            binario = s[7] if len(s) > 7 and s[7] else None
            fermate.append("|".join([
                pulito(codice), str(campioni), str(media), ",".join(str(c) for c in cumulativi), str(soppressi),
                pulito(binario[0]) if binario else "", str(binario[1]) if binario else "0",
            ]))
        righe.append("\t".join([pulito(t["n"]), pulito(t["o"]), pulito(t["c"]), str(t["d"]), str(t.get("x", 0)), ";".join(fermate)]))
    with open(uscita, "w", encoding="utf-8") as f:
        f.write("\n".join(righe) + "\n")
    print(f"{len(righe) - 1} treni, finestra {dati['windowStart']} – {dati['windowEnd']}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
