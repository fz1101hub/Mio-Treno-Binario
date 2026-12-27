"""I pacchetti nuovi delle città sono almeno buoni come quelli pubblicati? Prima di sostituirli.

Uso: python3 -I controlla_citta.py <cartella nuova> <cartella di prima, può essere vuota>

Esce con errore se un file manca o non torna con l'impronta dell'indice, o se spariscono più di tre città su dieci.
"""
import hashlib
import json
import os
import sys


def indice(cartella):
    try:
        return json.load(open(os.path.join(cartella, "indice.json"), encoding="utf-8"))
    except (OSError, ValueError):
        return None


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    nuovo, prima = indice(sys.argv[1]), indice(sys.argv[2])
    if not nuovo or not nuovo.get("citta"):
        raise SystemExit("::error::manca l'indice delle città: resta quello di prima")
    for c in nuovo["citta"]:
        for tipo, voce in ((".bin", c), (".vivo", c.get("vivo"))):
            if voce is None:
                continue
            try:
                dati = open(os.path.join(sys.argv[1], c["id"] + tipo), "rb").read()
            except OSError:
                dati = b""
            if len(dati) != voce["byte"] or hashlib.sha256(dati).hexdigest() != voce["sha256"]:
                raise SystemExit(f"::error::{c['id']}{tipo}: il file non è quello dell'indice")
    sparite = {c["id"] for c in (prima or {}).get("citta", [])} - {c["id"] for c in nuovo["citta"]}
    if sparite and len(sparite) > 0.3 * len(prima["citta"]):
        raise SystemExit("::error::spariscono " + ", ".join(sorted(sparite)) + ": resta quello di prima")
    for x in sorted(sparite):
        print(f"::warning::{x}: non c'è più")
    print(f"controllo: {len(nuovo['citta'])} città")


if __name__ == "__main__":
    main()
