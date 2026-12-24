"""Genera i file .strings dell'app iPhone da iosApp/lingue.tsv.
Uso: python3 -I tools/ios/lingue.py [--controlla] (con --controlla non scrive: dice solo se sono aggiornati)."""
import os
import re
import sys

RADICE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "iosApp")
LINGUE = ["it", "en", "fr", "es", "de", "pt"]


def main():
    tabelle = {}
    for n, riga in enumerate(open(os.path.join(RADICE, "lingue.tsv"), encoding="utf-8"), 1):
        riga = riga.rstrip("\n")
        if not riga or riga.startswith("#") or riga.startswith("tabella\t"):
            continue
        c = riga.split("\t")
        assert len(c) == 8 and all(c), f"riga {n}: servono 8 colonne piene, sono {len(c)}"
        segni = [sorted(re.findall(r"\$\{\w+\}", x)) for x in c[1:]]
        if c[0] == "AppShortcuts":
            assert all(s == segni[0] for s in segni) and "${applicationName}" in segni[0], f"riga {n}: segnaposto diversi"
        for lingua, testo in zip(LINGUE, c[2:]):
            voci = tabelle.setdefault((lingua, c[0]), {})
            assert c[1] not in voci, f"riga {n}: «{c[1]}» c'è già"
            voci[c[1]] = testo
    vecchi = 0
    for (lingua, tabella), voci in tabelle.items():
        cartella = os.path.join(RADICE, "iOS", "Lingue", lingua + ".lproj")
        percorso = os.path.join(cartella, tabella + ".strings")
        prot = lambda x: x.replace("\\", "\\\\").replace('"', '\\"')
        testo = "/* Generato da tools/ios/lingue.py: modifica iosApp/lingue.tsv */\n" + "".join(
            f'"{prot(k)}" = "{prot(v)}";\n' for k, v in voci.items())
        attuale = open(percorso, encoding="utf-8").read() if os.path.exists(percorso) else None
        if attuale == testo:
            continue
        vecchi += 1
        if "--controlla" not in sys.argv:
            os.makedirs(cartella, exist_ok=True)
            open(percorso, "w", encoding="utf-8").write(testo)
    print(f"{len(tabelle)} file, {vecchi} {'da rigenerare' if '--controlla' in sys.argv else 'scritti'}")
    return 1 if vecchi and "--controlla" in sys.argv else 0


sys.exit(main())
