"""Scarica gli orari di Pianifica direttamente da chi li pubblica, senza passare da altre app.

Uso (in CI, workflow «Orari ufficiali»; sempre con python3 -I, quello che si scarica sono dati non fidati):
    python3 -I tools/orari/aggiorna_orari.py <cartella-archivi> <cartella-rapporto>

Per ogni fonte di pack.json:
  - «gtfs»: scarica il primo indirizzo che risponde (gli altri sono copie di riserva dello stesso file);
  - «netex»: scarica dal NAP CCISS e converte in GTFS con netex_gtfs.py (solo libreria standard, niente eseguito);
  - «pdf»: scarica il PDF dell'orario regionale di Trenitalia, ne prende le parole (parole_pdf.py, con pdfplumber) e le legge
    (orario_pdf.py, che si ferma se il PDF non è più fatto come prima). Se l'orario nuovo non è ancora cominciato, fino ad allora
    restano le corse di quello vecchio;
  - «github»: la conversione GTFS di Clément Desouche dei dati NAP di Italo e Trenitalia, all'ultimo commit che ha
    toccato il file.
Poi controlla il file: si apre, ha le tabelle GTFS, ha corse ferroviarie nelle prossime due settimane. Se il controllo
non passa, o il file nuovo non ha corse e il precedente sì, resta il file della settimana prima (la cartella degli
archivi è nella cache della CI). Ogni fonte è a sé: una che non risponde non ferma le altre.

Scrive nella cartella del rapporto «archivi.json» (esito, impronta, validità di ogni fonte), «rapporto.md» (la
tabella per il riepilogo del workflow) e «tempo-reale.json» (peso e forma dei flussi «tempoReale» di pack.json). Esce con errore solo se non resta nessun archivio.
"""

import csv
import datetime
import hashlib
import io
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

QUI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, QUI)  # solo per gli script accanto a questo file; gli archivi sono altrove

import netex_gtfs  # noqa: E402
import orario_pdf  # noqa: E402
import parole_pdf  # noqa: E402
import tempo_reale  # noqa: E402

AGENTE = "MioTreno-orari/1.0 (aggiornamento settimanale degli orari aperti per l'app open source Mio Treno)"
MASSIMO_BYTE = 400 * 1024 * 1024
MASSIMO_ESTRATTO = 3 * 1024 * 1024 * 1024
ATTESA_SECONDI = 120
MASSIMO_SECONDI = 300
TENTATIVI = 3
GIORNI_CONTROLLO = 14
FERROVIARI = {2} | set(range(100, 200))
BUS = {3} | set(range(700, 800))
NECESSARI = ("stops.txt", "routes.txt", "trips.txt", "stop_times.txt")


def pulito(testo, quanto=200):
    """Testo che arriva da fuori (errori, intestazioni) reso innocuo per il log e il riepilogo."""
    testo = re.sub(r"[^\w .,:;/()\[\]'=+%-]", "?", str(testo))
    return testo.replace("::", ": :")[:quanto]


class SoloWeb(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not newurl.lower().startswith(("https://", "http://")):
            raise urllib.error.HTTPError(newurl, code, "rinvio non permesso", headers, fp)
        if req.full_url.lower().startswith("https://") and not newurl.lower().startswith("https://"):
            raise urllib.error.HTTPError(newurl, code, "rinvio da https a http", headers, fp)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


APRI = urllib.request.build_opener(SoloWeb())


def scarica(url, destinazione, intestazioni=None):
    ultimo = None
    # Un sito che manda un byte ogni tanto non fa scattare l'attesa della rete: c'è un tempo massimo per tutto il file.
    fine = time.time() + MASSIMO_SECONDI
    for tentativo in range(TENTATIVI):
        try:
            richiesta = urllib.request.Request(url, headers={"User-Agent": AGENTE, **(intestazioni or {})})
            with APRI.open(richiesta, timeout=ATTESA_SECONDI) as r, open(destinazione, "wb") as out:
                letti = 0
                while True:
                    blocco = r.read1(1 << 20)
                    if not blocco:
                        break
                    if time.time() > fine:
                        raise TimeoutError(f"oltre {MASSIMO_SECONDI // 60} minuti")
                    letti += len(blocco)
                    if letti > MASSIMO_BYTE:
                        raise ValueError(f"oltre {MASSIMO_BYTE // (1024 * 1024)} MB")
                    out.write(blocco)
            return letti
        except urllib.error.HTTPError as e:
            ultimo = f"HTTP {e.code}" + (" verso " + pulito(e.url, 120) if 300 <= e.code < 400 else "")
            if e.code < 500 and e.code != 429:
                break
        except (urllib.error.URLError, TimeoutError, OSError, ValueError) as e:
            ultimo = f"{type(e).__name__}: {pulito(getattr(e, 'reason', e))}"
        if time.time() > fine:
            break
        time.sleep(5 * (tentativo + 1))
    raise RuntimeError(ultimo or "non scaricato")


def ultimo_commit(repo, file):
    url = f"https://api.github.com/repos/{repo}/commits?path={file}&per_page=1"
    intestazioni = {"Accept": "application/vnd.github+json"}
    if os.environ.get("GITHUB_TOKEN"):
        intestazioni["Authorization"] = "Bearer " + os.environ["GITHUB_TOKEN"]
    richiesta = urllib.request.Request(url, headers={"User-Agent": AGENTE, **intestazioni})
    with APRI.open(richiesta, timeout=60) as r:
        dati = json.loads(r.read(1 << 20))
    commit = dati[0]["sha"] if dati else ""
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise RuntimeError("commit non trovato")
    return commit


def impronta(percorso):
    h = hashlib.sha256()
    with open(percorso, "rb") as f:
        for blocco in iter(lambda: f.read(1 << 20), b""):
            h.update(blocco)
    return h.hexdigest()


def righe(archivio, nome):
    with archivio.open(nome) as f:
        yield from csv.DictReader(io.TextIOWrapper(f, encoding="utf-8-sig", newline=""))


def epoca(aaaammgg):
    return datetime.date(int(aaaammgg[0:4]), int(aaaammgg[4:6]), int(aaaammgg[6:8]))


def controlla(percorso, pack, oggi):
    """Il riassunto di un archivio GTFS, o un'eccezione se non va: corse ferroviarie attive nei prossimi giorni,
    primo e ultimo giorno con corse ferroviarie."""
    archivio = zipfile.ZipFile(percorso)
    nomi = set(archivio.namelist())
    if sum(i.file_size for i in archivio.infolist()) > MASSIMO_ESTRATTO:
        raise ValueError("archivio troppo grande da estratto")
    mancano = [n for n in NECESSARI if n not in nomi]
    if mancano or not ({"calendar.txt", "calendar_dates.txt"} & nomi):
        raise ValueError("mancano " + ", ".join(mancano or ["calendar.txt"]))
    scelte = set(pack.get("linee", []))
    linee = set()
    for r in righe(archivio, "routes.txt"):
        try:
            tipo = int((r.get("route_type") or "-1").strip())
        except ValueError:
            continue
        if scelte:
            if r.get("route_id") in scelte:
                linee.add(r["route_id"])
        elif tipo in FERROVIARI or (pack.get("bus") and tipo in BUS):
            linee.add(r["route_id"])
    if not linee:
        raise ValueError("nessuna linea ferroviaria")
    servizi_usati = {}
    for r in righe(archivio, "trips.txt"):
        if r.get("route_id") in linee:
            servizi_usati[r.get("service_id")] = servizi_usati.get(r.get("service_id"), 0) + 1
    if not servizi_usati:
        raise ValueError("nessuna corsa ferroviaria")
    giorni = {s: set() for s in servizi_usati}
    settimana = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]
    if "calendar.txt" in nomi:
        for r in righe(archivio, "calendar.txt"):
            s = r.get("service_id")
            if s not in giorni:
                continue
            g, fine = epoca(r["start_date"]), epoca(r["end_date"])
            if (fine - g).days > 800:
                fine = g + datetime.timedelta(days=800)
            while g <= fine:
                if r.get(settimana[g.weekday()]) == "1":
                    giorni[s].add(g)
                g += datetime.timedelta(days=1)
    if "calendar_dates.txt" in nomi:
        for r in righe(archivio, "calendar_dates.txt"):
            s = r.get("service_id")
            if s not in giorni:
                continue
            g = epoca(r["date"])
            if r.get("exception_type") == "1":
                giorni[s].add(g)
            else:
                giorni[s].discard(g)
    finestra = {oggi + datetime.timedelta(days=i) for i in range(GIORNI_CONTROLLO)}
    attive = sum(n for s, n in servizi_usati.items() if giorni[s] & finestra)
    tutti = set().union(*giorni.values())
    if not tutti:
        raise ValueError("nessun giorno di servizio")
    # Le fermate delle corse ci sono davvero (basta trovarne una).
    viaggi = {r["trip_id"] for r in righe(archivio, "trips.txt") if r.get("route_id") in linee}
    if not any(r.get("trip_id") in viaggi for r in righe(archivio, "stop_times.txt")):
        raise ValueError("corse senza fermate")
    return {"corse": sum(servizi_usati.values()), "attive": attive, "primo": min(tutti).isoformat(),
            "ultimo": max(tutti).isoformat()}


def procura(pack, cartella):
    """Scarica la fonte del pack in un file nuovo (GTFS) e dice da dove viene."""
    fonte = pack["fonte"]
    grezzo = os.path.join(cartella, pack["id"] + ".scaricato")
    nuovo = os.path.join(cartella, pack["id"] + ".nuovo.zip")
    for p in (grezzo, nuovo):
        if os.path.exists(p):
            os.remove(p)
    if fonte["tipo"] == "github":
        try:
            commit = ultimo_commit(fonte["repo"], fonte["file"])
        except Exception:  # noqa: BLE001 - senza l'API, l'ultima versione del ramo principale
            commit = "HEAD"
        url = f"https://raw.githubusercontent.com/{fonte['repo']}/{commit}/{fonte['file']}"
        scarica(url, nuovo)
        return nuovo, url
    errori = []
    for url in fonte["url"]:
        try:
            scarica(url, grezzo if fonte["tipo"] in ("netex", "pdf") else nuovo)
        except RuntimeError as e:
            errori.append(f"{url.split('/')[2]}: {e}")
            continue
        if fonte["tipo"] == "netex":
            netex_gtfs.convert(Path(grezzo), Path(nuovo), source_label=pack["nome"])
            os.remove(grezzo)
        elif fonte["tipo"] == "pdf":
            orario_pdf.gtfs(parole_pdf.parole(grezzo), nuovo, pack)
            os.remove(grezzo)
            prima = os.path.join(cartella, pack["id"] + ".zip")
            if os.path.exists(prima):
                orario_pdf.tieni_i_giorni_prima(prima, nuovo)
        return nuovo, url
    raise RuntimeError("; ".join(errori))


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    cartella, uscita = sys.argv[1], sys.argv[2]
    os.makedirs(cartella, exist_ok=True)
    os.makedirs(uscita, exist_ok=True)
    oggi = datetime.date.today()
    precedente = {}
    try:
        precedente = json.load(open(os.path.join(cartella, "archivi.json"), encoding="utf-8"))
    except (OSError, ValueError):
        pass
    elenco = json.load(open(os.path.join(QUI, "pack.json"), encoding="utf-8"))["pack"]
    esiti = {}
    for pack in elenco:
        attuale = os.path.join(cartella, pack["id"] + ".zip")
        prima = precedente.get(pack["id"], {}) if os.path.exists(attuale) else {}
        esito = {"fonte": prima.get("fonte"), "sha256": prima.get("sha256"), "scaricato": prima.get("scaricato")}
        inizio = time.time()
        try:
            nuovo, url = procura(pack, cartella)
            sha = impronta(nuovo)
            if sha == prima.get("sha256"):
                os.remove(nuovo)
                esito.update(controlla(attuale, pack, oggi), esito="uguale", fonte=url)
            else:
                dati = controlla(nuovo, pack, oggi)
                vecchi = None
                if os.path.exists(attuale):
                    try:
                        vecchi = controlla(attuale, pack, oggi)
                    except Exception:  # noqa: BLE001 - un archivio rovinato in cache vale come assente
                        vecchi = None
                if dati["attive"] == 0 and vecchi and vecchi["attive"] > 0:
                    os.remove(nuovo)
                    esito.update(vecchi, esito="tenuto il precedente: il nuovo non ha corse nei prossimi giorni")
                else:
                    os.replace(nuovo, attuale)
                    esito.update(dati, esito="nuovo", fonte=url, sha256=sha, scaricato=oggi.isoformat())
        except Exception as e:  # noqa: BLE001 - ogni fonte è a sé
            motivo = pulito(f"{type(e).__name__}: {e}")
            if os.path.exists(attuale):
                try:
                    esito.update(controlla(attuale, pack, oggi), esito="tenuto il precedente: " + motivo)
                except Exception:  # noqa: BLE001
                    os.remove(attuale)
                    esito.update(esito="mancante: " + motivo)
            else:
                esito.update(esito="mancante: " + motivo)
        for p in (os.path.join(cartella, pack["id"] + ".nuovo.zip"), os.path.join(cartella, pack["id"] + ".scaricato")):
            if os.path.exists(p):
                os.remove(p)
        esito["secondi"] = round(time.time() - inizio)
        if os.path.exists(attuale):
            esito["byte"] = os.path.getsize(attuale)
        esiti[pack["id"]] = esito
        print(f"{pack['id']}: {esito['esito']} ({esito.get('attive', 0)} corse nei prossimi {GIORNI_CONTROLLO} giorni, "
              f"fino al {esito.get('ultimo', '?')})", flush=True)
    json.dump(esiti, open(os.path.join(cartella, "archivi.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    json.dump(esiti, open(os.path.join(uscita, "archivi.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    righe_md = [f"### Orari ufficiali, {oggi.isoformat()}", "",
                "| Fonte | Esito | Corse nei prossimi 14 giorni | Fino al | MB | Da |", "|---|---|---|---|---|---|"]
    avvisi = []
    for pack in elenco:
        e = esiti[pack["id"]]
        da = (e.get("fonte") or "").split("/")[2] if e.get("fonte") else ""
        righe_md.append(f"| {pack['nome']} | {e['esito']} | {e.get('attive', '')} | {e.get('ultimo', '')} | "
                        f"{round(e.get('byte', 0) / 1048576, 1) if e.get('byte') else ''} | {da} |")
        if e.get("ultimo") and epoca(e["ultimo"].replace("-", "")) < oggi + datetime.timedelta(days=21):
            avvisi.append(f"{pack['nome']}: orario fino al {e['ultimo']}, quello nuovo non è ancora pubblicato")
        if not e["esito"].startswith(("nuovo", "uguale")):
            avvisi.append(f"{pack['nome']}: {e['esito']}")
    vivi = {}
    for flusso in json.load(open(os.path.join(QUI, "pack.json"), encoding="utf-8")).get("tempoReale", []):
        try:
            vivi[flusso["id"]] = v = tempo_reale.riassunto(flusso["url"], AGENTE, flusso.get("cerca", "$^"))
            print(f"tempo reale {flusso['id']}: {v['corse']} corse, {v['avvisi']} avvisi, {v['byteInRete']} byte in rete, {v['byte']} estratti")
        except Exception as e:  # noqa: BLE001 - è solo un controllo
            vivi[flusso["id"]] = {"errore": pulito(f"{type(e).__name__}: {e}")}
            avvisi.append(f"tempo reale {flusso['id']}: {vivi[flusso['id']]['errore']}")
    rfi = json.load(open(os.path.join(QUI, "pack.json"), encoding="utf-8")).get("monitor")
    if rfi:
        try:
            vivi["monitor"] = m = tempo_reale.monitor(rfi["url"], list(rfi["stazioni"]), AGENTE)
            for nome, numero in rfi["stazioni"].items():
                if m[nome].get("numero") != numero:
                    avvisi.append(f"monitor RFI: {nome} non è più {numero} ma {m[nome].get('numero')}: va cambiato in Francia.kt e in pack.json")
        except Exception as e:  # noqa: BLE001 - è solo un controllo
            vivi["monitor"] = {"errore": pulito(f"{type(e).__name__}: {e}")}
            avvisi.append(f"monitor RFI: {vivi['monitor']['errore']}")
    json.dump(vivi, open(os.path.join(uscita, "tempo-reale.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    if avvisi:
        righe_md += ["", "**Da guardare**", ""] + [f"- {a}" for a in avvisi]
    open(os.path.join(uscita, "rapporto.md"), "w", encoding="utf-8").write("\n".join(righe_md) + "\n")
    open(os.path.join(uscita, "avvisi.txt"), "w", encoding="utf-8").write("\n".join(avvisi) + ("\n" if avvisi else ""))
    if not any(os.path.exists(os.path.join(cartella, p["id"] + ".zip")) for p in elenco):
        raise SystemExit("nessun archivio disponibile")


if __name__ == "__main__":
    main()
