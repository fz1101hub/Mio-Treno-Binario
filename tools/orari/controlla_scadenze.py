"""Gli orari pubblicati stanno per finire, o una fonte importante è ferma da troppo? Allora il lavoro diventa rosso e GitHub
avvisa con una mail. Si fa dopo la pubblicazione: l'indice buono è già al suo posto.

Uso: python3 -I controlla_scadenze.py <archivi.json>              gli orari dei treni (aggiorna_orari.py)
     python3 -I controlla_scadenze.py --citta <indice.json>       quelli delle città (costruisci_citta.py)
"""
import datetime
import json
import os
import sys

# Senza una di queste Pianifica non serve più a tanti.
IMPORTANTI = {"trenitalia": "Trenitalia", "italo": "Italo", "trenord": "Trenord", "eav": "EAV", "sta": "Alto Adige", "cotral": "Cotral", "tper": "Trenitalia Tper"}
GIORNI_AVANTI = 5
GIORNI_FERMA = 21
# Più di così e un pacchetto di città è quello di prima, tenuto perché la fonte non risponde.
GIORNI_CITTA = 21


def treni(percorso, oggi):
    male = []
    archivi = json.load(open(percorso, encoding="utf-8"))
    for i, nome in IMPORTANTI.items():
        a = archivi.get(i) or {}
        ultimo = a.get("ultimo")
        if not ultimo or not a.get("attive"):
            male.append(f"{nome}: nessuna corsa nei prossimi giorni")
        elif datetime.date.fromisoformat(ultimo) < oggi + datetime.timedelta(days=GIORNI_AVANTI):
            male.append(f"{nome}: l'orario finisce il {ultimo} e quello nuovo non c'è")
        if not str(a.get("esito", "")).startswith(("nuovo", "uguale")) and a.get("scaricato") and \
                datetime.date.fromisoformat(a["scaricato"]) < oggi - datetime.timedelta(days=GIORNI_FERMA):
            male.append(f"{nome}: non si scarica, l'archivio è del {a['scaricato']} ({a.get('esito')})")
    return male


def citta(percorso, oggi):
    pubblicate = json.load(open(percorso, encoding="utf-8"))["citta"]
    catalogo = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "citta", "citta.json"), encoding="utf-8"))["citta"]
    ci_sono = {c["id"] for c in pubblicate}
    return [f"{c['nome']}: gli orari sono quelli del {c['primo']}, la fonte non risponde più" for c in pubblicate
            if datetime.date.fromisoformat(c["primo"]) < oggi - datetime.timedelta(days=GIORNI_CITTA)] \
        + [f"{c['nome']}: non c'è più, la fonte non risponde e il pacchetto di prima è scaduto" for c in catalogo if c["id"] not in ci_sono]


def main():
    oggi = datetime.date.today()
    if len(sys.argv) == 3 and sys.argv[1] == "--citta":
        male = citta(sys.argv[2], oggi)
    elif len(sys.argv) == 2:
        male = treni(sys.argv[1], oggi)
    else:
        raise SystemExit(__doc__)
    for m in male:
        print("::error::" + m)
    if male:
        raise SystemExit("da guardare: gli orari già pubblicati restano al loro posto")
    print("scadenze a posto")


if __name__ == "__main__":
    main()
