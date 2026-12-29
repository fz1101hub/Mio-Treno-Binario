#!/usr/bin/env python3
"""I luoghi da vedere dal treno, da Wikidata (CC0): castelli, abbazie, siti archeologici, montagne, fari… Uso: luoghi_wikidata.py <uscita.json>"""
import json
import sys
import time
import urllib.parse
import urllib.request

AGENTE = "MioTreno-linee/1.0 (app open source Mio Treno; https://github.com/fz1101hub/Mio-Treno-Binario)"

# genere: (classi di Wikidata, quante voci di Wikipedia almeno)
GENERI = {
    "castello": (["Q23413", "Q57821", "Q1785071", "Q744099"], 3),
    "abbazia": (["Q160742", "Q44613", "Q1128397", "Q5393308"], 4),
    "santuario": (["Q697295", "Q29553", "Q120560"], 6),
    "archeologia": (["Q839954", "Q15661340", "Q474", "Q44539"], 5),
    "villa": (["Q3950", "Q16560"], 6),
    "faro": (["Q39715"], 3),
    "torre": (["Q12518", "Q1440300", "Q6017969"], 5),
    "ponte": (["Q12280"], 8),
    "montagna": (["Q8502", "Q8072", "Q46831"], 8),
    "isola": (["Q23442"], 10),
}


def chiedi(q):
    url = "https://query.wikidata.org/sparql?format=json&query=" + urllib.parse.quote(q)
    for prova in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": AGENTE, "Accept": "application/sparql-results+json"}), timeout=120) as r:
                return json.load(r)["results"]["bindings"]
        except Exception as e:  # noqa: BLE001 - si riprova, poi si ferma il lavoro
            print("  ", e, flush=True)
            time.sleep(15 * (prova + 1))
    raise SystemExit("Wikidata non risponde")


def main():
    fuori = {}
    for genere, (classi, minimo) in GENERI.items():
        prima = len(fuori)
        for c in classi:
            q = f"""SELECT ?i ?nome ?coord ?voci (MAX(?q) AS ?quota) WHERE {{
              ?i wdt:P31/wdt:P279* wd:{c}; wdt:P17 wd:Q38; wdt:P625 ?coord; wikibase:sitelinks ?voci. FILTER(?voci >= {minimo})
              ?i rdfs:label ?nome. FILTER(LANG(?nome) = "it") OPTIONAL {{ ?i wdt:P2044 ?q }}
              FILTER NOT EXISTS {{ ?i wdt:P576 [] }} }} GROUP BY ?i ?nome ?coord ?voci"""
            for r in chiedi(q):
                p = r["coord"]["value"]
                if not p.startswith("Point("):
                    continue
                lon, lat = (float(x) for x in p[6:-1].split())
                qid = r["i"]["value"].rsplit("/", 1)[1]
                if qid not in fuori:
                    fuori[qid] = {"id": qid, "nome": r["nome"]["value"], "genere": genere, "lon": round(lon, 5), "lat": round(lat, 5), "voci": int(r["voci"]["value"]),
                                  **({"quota": round(float(r["quota"]["value"]))} if "quota" in r else {})}
            time.sleep(2)
        print(f"{genere}: {len(fuori) - prima}", flush=True)
    with open(sys.argv[1], "w", encoding="utf-8") as f:
        json.dump(sorted(fuori.values(), key=lambda x: -x["voci"]), f, ensure_ascii=False, separators=(",", ":"))
    print(len(fuori), "luoghi")


if __name__ == "__main__":
    main()
