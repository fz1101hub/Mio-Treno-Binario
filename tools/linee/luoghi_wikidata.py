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


def chiedi(q, prove=6, ferma=True):
    url = "https://query.wikidata.org/sparql?format=json&query=" + urllib.parse.quote(q)
    for prova in range(prove):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": AGENTE, "Accept": "application/sparql-results+json"}), timeout=120) as r:
                return json.load(r)["results"]["bindings"]
        except Exception as e:  # noqa: BLE001 - si riprova, poi si ferma il lavoro
            print("  ", e, flush=True)
            time.sleep(15 * (prova + 1))
    if ferma:
        raise SystemExit("Wikidata non risponde")
    return None


# Città e borghi in alto, che dal treno si vedono interi: si prendono dai Comuni di Wikidata per nome.
ALTURE = """Orvieto Assisi Cortona Spello Narni Todi Spoleto Montefalco Gubbio Orte Amelia Fiesole Certaldo Montepulciano Chiusi Volterra
Loreto Recanati Osimo Fermo Atri Vasto Ortona Ostuni Matera Erice Taormina Enna Calascibetta Cefalù Modica Ragusa Tropea Scilla Pizzo Amantea Maratea Pisciotta
Ravello Anagni Alatri Veroli Segni Cori Sermoneta Sezze Norma Priverno Fondi Sperlonga Gaeta Tivoli Frascati Bergamo Mondovì Saluzzo Bard Brunico Vipiteno Chiusa
Vernazza Cervo Pitigliano Bracciano Celano Pacentro Castel_Gandolfo Rocca_di_Papa Civita_Castellana Magliano_Sabina
Città_della_Pieve Panicale Passignano_sul_Trasimeno Castiglione_del_Lago Castiglion_Fiorentino Bertinoro Verucchio Gradara Castelfidardo Potenza_Picena Grottammare
Sant'Angelo_Lodigiano Monselice Este Montagnana Soave Conegliano Asolo Feltre Gemona_del_Friuli Venzone Duino-Aurisina Chieti Benevento Ariano_Irpino Rocca_Imperiale
Bova Gerace Stilo Squillace Badolato Santa_Severina Calatabiano Forza_d'Agrò Savoca Castelmola Gangi Caccamo Termini_Imerese Agrigento Caltabellotta Bosa Castelsardo Oristano""".split()


def main():
    fuori = {}
    nomi = " ".join(json.dumps(n.replace("_", " "), ensure_ascii=False) + "@it" for n in ALTURE)
    for r in chiedi(f"""SELECT ?i ?nome ?coord ?voci (MAX(?q) AS ?quota) WHERE {{ VALUES ?nome {{ {nomi} }} ?i rdfs:label ?nome; wdt:P31/wdt:P279* wd:Q747074; wdt:P625 ?coord;
          wikibase:sitelinks ?voci. OPTIONAL {{ ?i wdt:P2044 ?q }} }} GROUP BY ?i ?nome ?coord ?voci"""):
        lon, lat = (float(x) for x in r["coord"]["value"][6:-1].split())
        qid = r["i"]["value"].rsplit("/", 1)[1]
        fuori[qid] = {"id": qid, "nome": r["nome"]["value"], "genere": "borgo", "lon": round(lon, 5), "lat": round(lat, 5), "voci": int(r["voci"]["value"]),
                      **({"quota": round(float(r["quota"]["value"]))} if "quota" in r else {})}
    print("borghi:", len(fuori), "di", len(ALTURE), "| mancano:", [n for n in ALTURE if n.replace("_", " ") not in {x["nome"] for x in fuori.values()}], flush=True)
    time.sleep(2)
    for genere, (classi, minimo) in GENERI.items():
        prima = len(fuori)
        for c in classi:
            q = f"""SELECT ?i ?nome ?coord ?voci (MAX(?q) AS ?quota) WHERE {{
              ?i wdt:P31@CAMMINO@ wd:{c}; wdt:P17 wd:Q38; wdt:P625 ?coord; wikibase:sitelinks ?voci. FILTER(?voci >= {minimo})
              ?i rdfs:label ?nome. FILTER(LANG(?nome) = "it") OPTIONAL {{ ?i wdt:P2044 ?q }}
              FILTER NOT EXISTS {{ ?i wdt:P576 [] }} }} GROUP BY ?i ?nome ?coord ?voci"""
            # Con le sottoclassi qualche volta è troppo per il servizio: allora quelle di primo livello.
            righe = chiedi(q.replace("@CAMMINO@", "/wdt:P279*"), 3, False) or chiedi(q.replace("@CAMMINO@", "/wdt:P279?"))
            for r in righe:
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
    # I nomi nelle altre lingue dell'app, per i luoghi conosciuti anche all'estero.
    famosi = [x for x in fuori.values() if x["voci"] >= 10]
    for i in range(0, len(famosi), 250):
        ids = " ".join("wd:" + x["id"] for x in famosi[i:i + 250])
        for r in chiedi(f"""SELECT ?i ?n WHERE {{ VALUES ?i {{ {ids} }} ?i rdfs:label ?n. FILTER(LANG(?n) IN ("en", "fr", "es", "de", "pt")) }}"""):
            x = fuori[r["i"]["value"].rsplit("/", 1)[1]]
            x.setdefault("nomi", {})[r["n"]["xml:lang"]] = r["n"]["value"]
        time.sleep(2)
    with open(sys.argv[1], "w", encoding="utf-8") as f:
        json.dump(sorted(fuori.values(), key=lambda x: -x["voci"]), f, ensure_ascii=False, separators=(",", ":"))
    print(len(fuori), "luoghi")


if __name__ == "__main__":
    main()
