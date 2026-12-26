"""Il catalogo pubblico del National Access Point (CCISS, Ministero delle Infrastrutture e dei Trasporti): quali aziende di
trasporto ci sono e con che numero si scarica il loro orario NeTEx di livello 1.

Uso (in CI, sempre con python3 -I; quello che si scarica sono dati non fidati):
    python3 -I tools/citta/catalogo_nap.py catalogo <uscita.json>
        scrive {"IT-ITH5-SETA-MOREPC": {"file": 399084, "dataset": 1561, "titolo": "RAP Regione Emilia-Romagna - NeTEx Livello 1"}, …}
    python3 -I tools/citta/catalogo_nap.py esplora <catalogo.json> <cartella-archivi> <uscita.md> [altri GTFS: nome=indirizzo …]
        scarica gli orari dei bus del catalogo e degli indirizzi in più, e per ognuno dice aziende, linee, corse, giorni e zona:
        serve a scegliere cosa mettere in citta.json. Non pubblica niente.

    python3 -I tools/citta/catalogo_nap.py guarda <cartella-archivi> <nome…>
        stampa qualche linea e qualche fermata così come sono scritte: serve per i nomi in citta.json.

Quando un'azienda manda un orario nuovo il numero del file può cambiare, il nome no: per questo si guarda ogni volta.
"""
import html
import json
import os
import re
import sys
import time
import zipfile
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

QUI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, QUI)
sys.path.insert(0, os.path.join(os.path.dirname(QUI), "orari"))

import aggiorna_orari as orari  # noqa: E402
import netex_gtfs  # noqa: E402

BASE = "https://www.cciss.it"
ELENCO = BASE + "/nap/mmtis/public/catalog/Dataset"
FILE = BASE + "/nap/mmtis/public/api/v1/download/blob/Asset/{}/{}"
# Che cosa non è un orario di mezzi urbani, o ce l'abbiamo già.
FUORI = re.compile(r"TRENITALIA|ITALO|FLIXBUS|TRENORD|PARK|SH-MOB|VOLI|OpenCharge|BIT-MOBILITY|DOTT|PIKYRENT|Bike|VAIMOO|SKI|FUNBUS|NAV-", re.IGNORECASE)


def pagina(url, cartella):
    percorso = os.path.join(cartella, "pagina.html")
    orari.scarica(url, percorso)
    return open(percorso, encoding="utf-8", errors="replace").read()


def pagine_elenco(cartella):
    """Le pagine dell'elenco, seguendo i numeri in fondo a ognuna."""
    da_fare, viste = [ELENCO], {}
    while da_fare and len(viste) < 20:
        u = da_fare.pop(0)
        if u in viste:
            continue
        viste[u] = pagina(u, cartella)
        for x in re.findall(r'href="([^"]*catalog/Dataset\?[^"]+)"', viste[u]):
            x = html.unescape(x)
            x = BASE + x if x.startswith("/") else x
            if x.startswith(ELENCO + "?") and re.search(r"page", x) and x not in viste and not re.search(r"facet|format|tag|sort", x, re.IGNORECASE):
                da_fare.append(x)
    return viste


def noti():
    return json.load(open(os.path.join(QUI, "nap.json"), encoding="utf-8"))


def altri_cataloghi():
    """Gli archivi GTFS italiani del Mobility Database (MobilityData): di ognuno la licenza e la copia più recente."""
    import csv
    percorso = os.path.join(os.environ.get("RUNNER_TEMP", "/tmp"), "feeds_v2.csv")
    orari.scarica("https://files.mobilitydatabase.org/feeds_v2.csv", percorso)
    for r in csv.DictReader(open(percorso, encoding="utf-8", errors="replace", newline="")):
        if r.get("location.country_code") == "IT" and r.get("data_type") == "gtfs" and r.get("status") != "deprecated":
            print(" | ".join(str(r.get(k) or "")[:110] for k in ("id", "status", "provider", "name", "location.municipality", "urls.direct_download", "urls.latest", "urls.license",
                                                                 "feed_contact_email", "is_official")))


def catalogo(uscita):
    """Il catalogo di oggi sopra quello già noto (nap.json): se il sito non risponde vale quello."""
    noto = noti()
    try:
        altri_cataloghi()
    except Exception as e:  # noqa: BLE001 - è solo per guardare
        print("Mobility Database non letto:", type(e).__name__, orari.pulito(e))
    try:
        oggi = leggi_catalogo()
    except Exception as e:  # noqa: BLE001 - senza il sito si va avanti con quello noto
        print("catalogo non letto:", type(e).__name__, orari.pulito(e))
        oggi = {}
    for n in sorted(oggi):
        if n not in noto or noto[n]["file"] != oggi[n]["file"]:
            print("nuovo" if n not in noto else "cambiato", n, oggi[n])
    json.dump({**noto, **oggi}, open(uscita, "w", encoding="utf-8"), ensure_ascii=False, indent=1, sort_keys=True)
    print(len(oggi), "aziende nel catalogo di oggi,", len(noto), "già note")


def leggi_catalogo():
    cartella = os.environ.get("RUNNER_TEMP", "/tmp")
    elenco = pagine_elenco(cartella)
    if len(elenco) == 1:
        # I numeri di pagina non sono collegamenti: si vede qui come sono fatti.
        testo = next(iter(elenco.values()))
        for m in list(re.finditer(r"pagin|page-link|»|&raquo;", testo))[:3]:
            print("PAGINE:", " ".join(testo[max(m.start() - 300, 0):m.start() + 900].split()))
    dataset = {}
    for testo in elenco.values():
        dataset.update(dict.fromkeys(re.findall(r'catalog/Dataset/(\d+)"', testo)))
    fuori = {}
    for d in dataset:
        try:
            testo = pagina(f"{ELENCO}/{d}", cartella)
        except RuntimeError as e:
            print("dataset", d, e)
            continue
        titolo = re.search(r"((?:RAP|OAP)[^<]*NeTEx[^<]*Livello (\d))", testo)
        titolo = " ".join(html.unescape(titolo.group(1)).split()) if titolo else ""
        nomi = [(m.start(), html.unescape(m.group(1)).strip()) for m in re.finditer(r">\s*(IT-IT[A-Z0-9]*-[^<]*?)\s*-\s*Profilo NeTEx", testo)]
        file = [(m.start(), int(m.group(1))) for m in re.finditer(r"blob/Asset/(\d+)/", testo)]
        dataset[d] = (titolo, len(nomi))
        if not re.search(r"Livello 1\b", titolo):
            continue
        for i, (posto, nome) in enumerate(nomi):
            fine = nomi[i + 1][0] if i + 1 < len(nomi) else len(testo)
            suoi = [n for p, n in file if posto <= p < fine]
            if suoi and nome not in fuori:
                fuori[nome] = {"file": suoi[-1], "dataset": int(d), "titolo": titolo}
    print(len(elenco), "pagine,", len(dataset), "dataset:")
    for d, v in dataset.items():
        print(" ", d, v)
    if not fuori:
        # Per capire com'è cambiata la pagina.
        print(next(iter(elenco.values()), "")[:3000])
        posto = testo.find("blob/Asset/") if dataset else -1
        print(testo[max(posto - 3000, 0):posto + 300] if posto >= 0 else "nessun file nella pagina")
        raise RuntimeError("nessuna azienda nella pagina")
    return fuori


def accorcia(x, quanto=5):
    """La forma di un JSON: poche voci per elenco, testi corti, niente traduzioni."""
    if isinstance(x, dict):
        return {k: accorcia(v, quanto - 1) if quanto else "…" for k, v in list(x.items())[:25] if k not in ("_nextI18Next", "initialI18nStore")}
    if isinstance(x, list):
        return [accorcia(v, quanto - 1) if quanto else "…" for v in x[:2]] + ([f"… {len(x)}"] if len(x) > 2 else [])
    return x[:80] if isinstance(x, str) else x


def guarda(archivi, nomi):
    """Com'è scritto un orario: qualche linea e qualche fermata, così come sono nel NeTEx."""
    import gzip
    os.makedirs(archivi, exist_ok=True)
    try:
        testo = pagina(ELENCO, archivi)
        dati = json.loads(re.search(r'<script id="__NEXT_DATA__"[^>]*>(.*?)</script>', testo, re.DOTALL).group(1))
        propri = {k: v for k, v in dati["props"]["pageProps"].items() if k not in ("enumerations", "types", "searchResults", "dataType")}
        print("DATI DELLA PAGINA:", json.dumps(accorcia(propri), ensure_ascii=False)[:2500], json.dumps(accorcia(dati.get("query")), ensure_ascii=False))
        # Come la pagina chiede le altre: i numeri in fondo non sono collegamenti.
        print("INDIRIZZI:", json.dumps(dati.get("runtimeConfig"), ensure_ascii=False)[:1500])
        for x in re.findall(r'src="([^"]*_next/static/chunks/[^"]*\.js)"', testo):
            codice = pagina(BASE + x if x.startswith("/") else x, archivi)
            for m in list(re.finditer(r"extPublicApiEndpoint|searchResults|maxResults|orderBy|/search", codice))[:12]:
                print("CODICE", x.rsplit("/", 1)[-1], ":", " ".join(codice[max(m.start() - 200, 0):m.start() + 300].split()))
    except Exception as e:  # noqa: BLE001 - è solo per guardare
        print("pagina:", type(e).__name__, orari.pulito(e, 300))
    nap = {**noti(), **leggi_o_niente()}
    for nome in nomi:
        grezzo = os.path.join(archivi, "guarda.grezzo")
        print("=====", nome)
        try:
            orari.scarica(FILE.format(nap[nome]["file"], "checkedResource"), grezzo)
            dati = open(grezzo, "rb").read(3)
            f = gzip.open(grezzo, "rt", encoding="utf-8", errors="replace") if dati[:2] == b"\x1f\x8b" else open(grezzo, encoding="utf-8", errors="replace")
            conto, blocco, dentro = Counter(), "", ""
            with f:
                while (pezzo := f.read(1 << 16)):
                    blocco += pezzo
                    for m in re.finditer(r"<(Line|ScheduledStopPoint|StopPlace|ServiceJourney|DestinationDisplay)\b[^>]*>.*?</\1>", blocco, re.DOTALL):
                        conto[m.group(1)] += 1
                        if conto[m.group(1)] in (1, 2, 5, 9, 14) or (m.group(1) == "Line" and conto["Line"] < 40 and conto["Line"] % 6 == 0):
                            print(" ".join(m.group(0).split())[:900])
                        dentro = m.end()
                    if dentro:
                        blocco, dentro = blocco[dentro:], ""
                    if sum(conto.values()) > 20000 or len(blocco) > 40_000_000:
                        break
            print(dict(conto))
            copie = os.environ.get("COPIE")
            if copie:  # il file già convertito, per provarlo: sono dati pubblici
                gtfs = os.path.join(archivi, "guarda.zip")
                scarica_netex(nap[nome]["file"], nome, grezzo, gtfs)
                if os.path.getsize(gtfs) < 8_000_000:
                    os.replace(gtfs, os.path.join(copie, nome + ".zip"))
        except Exception as e:  # noqa: BLE001 - si passa al prossimo
            print(type(e).__name__, orari.pulito(e, 300))


def leggi_o_niente():
    try:
        return leggi_catalogo()
    except Exception as e:  # noqa: BLE001 - valgono i numeri noti
        print("catalogo non letto:", type(e).__name__, orari.pulito(e))
        return {}


def nomi_da(grezzo, elementi, campo):
    """{id: testo di <campo>} per ogni elemento, a pezzi: i file sono di centinaia di MB."""
    import gzip
    fuori, resto = {}, ""
    cerca = re.compile(rf"<({elementi})\b[^>]*\bid=\"([^\"]+)\"[^>]*>(.*?)</\1>", re.DOTALL)
    testo = re.compile(rf"<{campo}(?:\s[^>]*)?>([^<]+)</{campo}>")
    with open(grezzo, "rb") as f:
        compresso = f.read(2) == b"\x1f\x8b"
    with (gzip.open(grezzo, "rt", encoding="utf-8", errors="replace") if compresso else open(grezzo, encoding="utf-8", errors="replace")) as f:
        while pezzo := f.read(1 << 20):
            resto += pezzo
            fine = 0
            for m in cerca.finditer(resto):
                fine = m.end()
                t = testo.search(m.group(3))
                if t and t.group(1).strip():
                    fuori[m.group(2)] = html.unescape(t.group(1)).strip()
            # Quello che può ancora essere l'inizio di un elemento.
            resto = resto[max(fine, len(resto) - (1 << 20)):]
    return fuori


def correggi_nomi(grezzo, gtfs, campi):
    """[campi] dice da quale campo del NeTEx prendere il nome di linee e fermate, se quello solito è un codice interno."""
    import csv
    import io
    tabelle = {"routes.txt": ("route_id", "route_short_name", nomi_da(grezzo, "Line", campi["linea"]) if "linea" in campi else {}),
               "stops.txt": ("stop_id", "stop_name", nomi_da(grezzo, "ScheduledStopPoint|StopPlace|Quay", campi["fermata"]) if "fermata" in campi else {})}
    with zipfile.ZipFile(gtfs) as prima, zipfile.ZipFile(gtfs + ".nomi", "w", zipfile.ZIP_DEFLATED) as dopo:
        for n in prima.namelist():
            dati = prima.read(n)
            if n in tabelle and tabelle[n][2]:
                chiave, colonna, nomi = tabelle[n]
                lettore = csv.DictReader(io.StringIO(dati.decode("utf-8-sig")))
                uscita = io.StringIO()
                scrittore = csv.DictWriter(uscita, fieldnames=lettore.fieldnames, lineterminator="\n")
                scrittore.writeheader()
                quanti = 0
                for r in lettore:
                    if r[chiave] in nomi:
                        r[colonna] = nomi[r[chiave]]
                        quanti += 1
                    scrittore.writerow(r)
                print(f"nomi corretti in {n}: {quanti}")
                dati = uscita.getvalue().encode("utf-8")
            dopo.writestr(n, dati)
    os.replace(gtfs + ".nomi", gtfs)


def scarica_netex(numero, nome, grezzo, gtfs, campi=None):
    """L'ultimo file controllato dal NAP, o se manca l'ultimo ricevuto; convertito in GTFS."""
    errori = []
    for quale in ("checkedResource", "resource"):
        try:
            orari.scarica(FILE.format(numero, quale), grezzo)
            # Per i treni un numero da solo è un codice interno; per un autobus è il nome della linea.
            netex_gtfs.public_line_name = lambda v: v.strip()
            netex_gtfs.convert(Path(grezzo), Path(gtfs), source_label=nome)
            if campi:
                correggi_nomi(grezzo, gtfs, campi)
            return FILE.format(numero, quale)
        except Exception as e:  # noqa: BLE001 - si prova l'altro
            errori.append(f"{quale}: {type(e).__name__} {orari.pulito(e, 120)}")
        finally:
            if os.path.exists(grezzo):
                os.remove(grezzo)
    raise RuntimeError("; ".join(errori))


def esamina(lavoro):
    import costruisci_citta as citta
    nome, numero, url, archivi = lavoro
    inizio = time.time()
    base = os.path.join(archivi, re.sub(r"\W+", "-", nome))
    try:
        if numero:
            scarica_netex(numero, nome, base + ".grezzo", base + ".zip")
        else:
            orari.scarica(url, base + ".zip")
        z = zipfile.ZipFile(base + ".zip")
        aziende = sorted({n for _, n in citta.tabella(z, "agency.txt", ("agency_id", "agency_name"))})
        linee = list(citta.tabella(z, "routes.txt", ("route_type", "route_short_name", "route_long_name")))
        tipi = Counter(t for t, _, _ in linee)
        fermate = {s: (float(a), float(o)) for s, a, o in citta.tabella(z, "stops.txt", ("stop_id", "stop_lat", "stop_lon")) if a and o}
        corse = Counter(s for s, in citta.tabella(z, "trips.txt", ("service_id",)))
        date = [x for r in citta.tabella(z, "calendar.txt", ("start_date", "end_date")) for x in r]
        date += [d for d, t in citta.tabella(z, "calendar_dates.txt", ("date", "exception_type")) if t == "1"]
        la = sorted(p[0] for p in fermate.values())
        lo = sorted(p[1] for p in fermate.values())
        n = len(la)
        zona = f"{la[n // 20]:.2f}–{la[-1 - n // 20]:.2f}, {lo[n // 20]:.2f}–{lo[-1 - n // 20]:.2f}" if n else ""
        # Le zone con più fermate (un decimo di grado): dicono quali città ci sono.
        dense = ", ".join(f"{a / 10:.1f}/{o / 10:.1f}×{k}" for (a, o), k in Counter((round(p[0] * 10), round(p[1] * 10)) for p in fermate.values()).most_common(5))
        esempi = ", ".join(sorted({c or l[:20] for _, c, l in linee})[:12])
        return (nome, f"| {nome} | {'; '.join(aziende)[:90]} | {dict(tipi)} | {len(fermate)} | {sum(corse.values())} | {min(date, default='')}–{max(date, default='')} | {zona} | {dense} | {esempi} | "
                f"{os.path.getsize(base + '.zip') // 1024} KB, {time.time() - inizio:.0f} s |".replace("\n", " "))
    except Exception as e:  # noqa: BLE001 - ogni azienda è a sé
        return nome, f"| {nome} | **{type(e).__name__}** {orari.pulito(e, 300)} | | | | | | | | {time.time() - inizio:.0f} s |"
    finally:
        for f in (base + ".zip", base + ".grezzo"):
            if os.path.exists(f):
                os.remove(f)


def esplora(elenco, archivi, uscita, altri):
    os.makedirs(archivi, exist_ok=True)
    nap = json.load(open(elenco, encoding="utf-8"))
    lavori = [(n, v["file"], "", archivi) for n, v in sorted(nap.items()) if not FUORI.search(n)]
    lavori += [(a.partition("=")[0], 0, a.partition("=")[2], archivi) for a in altri]
    righe = {}
    with ProcessPoolExecutor(3) as gruppo:
        for nome, riga in gruppo.map(esamina, lavori):
            print(riga, flush=True)
            righe[nome] = riga
    with open(uscita, "w", encoding="utf-8") as f:
        f.write("| Nome | Aziende | Tipi di linea | Fermate | Corse | Giorni | Zona | Dove di più | Linee | Peso |\n|---|---|---|---|---|---|---|---|---|---|\n")
        f.write("\n".join(righe[n] for n, *_ in lavori) + "\n")


if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "catalogo":
        catalogo(sys.argv[2])
    elif len(sys.argv) >= 5 and sys.argv[1] == "esplora":
        esplora(sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5:])
    elif len(sys.argv) >= 4 and sys.argv[1] == "guarda":
        guarda(sys.argv[2], sys.argv[3:])
    else:
        raise SystemExit(__doc__)
