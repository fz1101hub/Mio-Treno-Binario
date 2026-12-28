#!/usr/bin/env python3
"""Le parole di un PDF con carattere, corpo e posizione: la materia prima di orario_pdf.py.

    python3 -I tools/orari/parole_pdf.py <file.pdf> <uscita.json.gz>

Il PDF arriva da fuori: si legge soltanto, con pdfplumber (pdfminer.six), e non si esegue niente. L'uscita è
{"caratteri": [nome…], "pagine": [[larghezza, altezza, [[carattere, corpo, x0, sopra, x1, testo]…]]…]}.
"""
import gzip
import json
import re
import sys

MASSIMO_PAGINE = 600
MASSIMO_CARATTERI = 40_000


def parole(percorso):
    import pdfplumber
    caratteri, pagine = {}, []
    with pdfplumber.open(percorso) as pdf:
        if len(pdf.pages) > MASSIMO_PAGINE:
            raise ValueError(f"{len(pdf.pages)} pagine: non è l'orario che ci si aspetta")
        for p in pdf.pages:
            if len(p.chars) > MASSIMO_CARATTERI:
                raise ValueError(f"pagina {p.page_number}: {len(p.chars)} caratteri")
            righe = []
            for c in p.chars:
                if not c.get("upright", True):
                    continue
                f = caratteri.setdefault(re.sub(r"^[A-Z]{6}\+", "", c["fontname"]), len(caratteri))
                corpo, x0, x1, sopra = round(c["size"], 1), c["x0"], c["x1"], c["top"]
                u = righe[-1] if righe else None
                # Attaccata alla lettera di prima, sulla stessa riga e con lo stesso carattere: è la stessa parola.
                if u and c["text"] != " " and u[0] == f and u[1] == corpo and abs(u[3] - sopra) < 0.6 and -0.5 <= x0 - u[4] < corpo * 0.18:
                    u[4] = x1
                    u[5] += c["text"]
                elif c["text"].strip():
                    righe.append([f, corpo, x0, sopra, x1, c["text"]])
            pagine.append([round(p.width, 1), round(p.height, 1), [[f, k, round(a, 1), round(s, 1), round(b, 1), t] for f, k, a, s, b, t in righe]])
            p.close()
    return {"caratteri": list(caratteri), "pagine": pagine}


if __name__ == "__main__":
    fuori = parole(sys.argv[1])
    with gzip.open(sys.argv[2], "wt", encoding="utf-8") as f:
        json.dump(fuori, f, ensure_ascii=False, separators=(",", ":"))
    print(len(fuori["pagine"]), "pagine,", sum(len(p[2]) for p in fuori["pagine"]), "parole; caratteri:", ", ".join(fuori["caratteri"]))
