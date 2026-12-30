"""Costruisce l'orario compatto di Mio Treno dagli archivi GTFS scaricati da aggiorna_orari.py.

Uso (sempre con python3 -I, gli archivi scaricati sono dati non fidati):
    python3 -I tools/orari/costruisci_orari.py <cartella-archivi> <file-uscita> [AAAAMMGG-inizio]

Per ogni pack di pack.json legge <cartella-archivi>/<id>.zip (se manca, il pack resta fuori e lo dice), tiene le
linee ferroviarie (route_type 2 e 100-199; con «bus» anche i bus di linea dell'impresa, 3 e 700-799; con «linee»
solo quelle), lega le fermate alle stazioni del catalogo curato e scrive un indice binario che il core condiviso di
Mio Treno legge su Android e iPhone (formato «MTO2», vedi Orario.kt).

Le regole per le stazioni e i cambi sono quelle di Binario (tools/build_ios_gtfs_schedule.py, GtfsStopStationResolver,
GtfsStationCodeIndex), riscritte qui:
  - una fermata di Trenitalia o Italo si lega prima per codice;
  - poi per nome, con le varianti («Brennero, Stazione di Brennero», «Linz Centrale 1», «Hbf»), solo se una sola
    stazione del catalogo con quel nome è entro 10 km (1 km per un alias); poi per inizio del nome entro 1 km; una
    fermata senza nome legato prende la stazione della sua stazione madre, se coerente;
  - le fermate che non si legano restano punti del loro pack, raggiunti a piedi (entro 600 m, 4,5 km/h + 2 min);
  - nei grandi nodi il cambio è di 10 minuti, altrove 5;
  - le fermate della SNCF portano il codice UIC: quelle italiane (83…) si legano per codice alla stazione ViaggiaTreno,
    le altre per nome, e se il catalogo non le ha diventano «fr:87756056»;
  - con «zona» restano solo le corse che fermano in quei riquadri (latitudini e longitudini), con tutte le loro fermate:
    della rete francese servono i treni che toccano la Riviera e il Fréjus;
  - nel pack Italo le corse che sono copie di un'altra corsa (itinerari commerciali) si tolgono nei giorni in cui
    l'altra viaggia;
  - le stazioni di un'impresa che non pubblica l'orario («senzaOrario») entrano senza treni e con il cambio a 0.
"""

import csv
import datetime
import hashlib
import io
import json
import math
import os
import re
import struct
import sys
import unicodedata
import zipfile
from collections import defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from calendario import modelli_dei_giorni  # noqa: E402

QUI = os.path.dirname(os.path.abspath(__file__))
GIORNI_MASSIMI = 400
# Le ferrovie del posto pubblicano spesso l'orario nuovo in ritardo: dopo la fine di quello vecchio, per tre mesi, valgono i
# giorni uguali (l'app lo dice). Per saperli si guarda anche due mesi indietro.
PASSATO = 63
PROLUNGA = 90
LIMITE_BYTE = 400 * 1024 * 1024
FERROVIARI = {2} | set(range(100, 200))
BUS = {3} | set(range(700, 800))
CAMBIO_MINUTI = 5
CAMBIO_GRANDI_NODI = 10
# SharedData.JourneyPlanner.LARGE_HUB_RAILWAY_CODES di Binario.
GRANDI_NODI = {
    "S00035", "S00219", "S01700", "S02430", "S02593", "S04700", "S05043", "S06421", "S07113", "S08217",
    "S08406", "S08409", "S09218", "S09818", "S11119", "S11145", "S11781", "S12002", "S12332",
}
PIEDI_METRI = 600.0
PIEDI_KMH = 4.5
PIEDI_MARGINE = 2
CATEGORIE = {
    "REG", "R", "RV", "RE", "REX", "IREG", "S", "SFM", "MET", "FR", "FA", "FB", "IC", "ICN", "EC", "EN", "ES",
    "ITA", "AV", "RJ", "RJX", "ICE", "TGV", "NJ", "MXP", "BUS",
}
VICINO_STESSO_NOME_KM = 1.0
INIZIO_NOME_KM = 1.0
MADRE_KM = 10.0
TUTTE = re.compile(r"\s*\(\s*tutte\b.*$", re.IGNORECASE)
# Nomi del catalogo che nell'app confondono: qui passano i treni di superficie.
NOMI = {"S06604": "Borgo S. Lorenzo", "S12889": "Assemini", "S01645": "Milano Porta Garibaldi", "NC000538": "Chambéry", "NC000937": "Lyon Part-Dieu", "NC000228": "Lyon Part-Dieu"}
# Dove il catalogo mette la stazione nel posto sbagliato: lontano dai binari di OpenStreetMap, o dove i tempi con le stazioni accanto non tornano. Il posto è
# quello dell'archivio di chi pubblica l'orario, controllato sugli stessi binari; il rapporto elenca le differenze (POSTO_DIVERSO_KM).
POSIZIONI = {
    "S03550": (45.754091, 13.656111),  # Bivio d'Aurisina: era sul ramo di Aurisina, due chilometri e mezzo più a est
    "S09043": (40.913000, 14.327700),  # Casalnuovo, sulla variante di Napoli Afragola: l'archivio la mette in mare
    "S06825": (43.231670, 11.563630),  # Asciano-Monte Oliveto Maggiore: era accanto ad Asciano
    "S11125": (41.115290, 16.897900),  # Bari Parco Sud
    "S11004": (41.111580, 16.915810),  # Bari Torre Quetta
    "S04524": (43.925220, 8.073070),  # Diano, sulla linea nuova
    "S12042": (38.197740, 15.258110),  # Milazzo, la stazione nuova
    "S02060": (46.790200, 11.978940),  # Perca Plan de Corones
    "S06952": (43.818070, 11.295430),  # Pian del Mugnone
    "S04506": (43.844820, 7.855270),  # Taggia Arma: era dentro una galleria
    "S02003": (46.054460, 11.135080),  # Trento Santa Chiara: era a Trento
    "S06602": (43.906370, 11.283130),  # Vaglia: era sopra la galleria dell'alta velocità
    "S08331": (41.949360, 12.470970),  # Vigna Clara: era a Ipogeo degli Ottavi
    "S11024": (41.779020, 15.445430),  # Apricena delle Ferrovie del Gargano
    "S11956": (38.862500, 16.564700),  # Catanzaro a Germaneto: era in città, sulla ferrovia a scartamento ridotto
    "S11975": (38.125240, 15.652600),  # Reggio Calabria Santa Caterina: era a Reggio Lido
    "S06040": (43.873890, 10.252400),  # Viareggio: era un chilometro più a sud
    # Queste nel catalogo stanno a qualche centinaio di metri dai binari, nell'archivio sopra.
    "S00075": (45.470920, 8.580170),  # Agognate
    "S01308": (45.783730, 9.080270),  # Como Camerlata
    "S01650": (45.468150, 9.217040),  # Milano Dateo
    "S04513": (43.960410, 8.138990),  # Andora
    "S05134": (44.216250, 11.189320),  # San Benedetto Val di Sambro
    "S05304": (45.079010, 11.139470),  # Ostiglia
    "S06013": (44.218800, 9.976630),  # Aulla Lunigiana
    "S09522": (40.699470, 14.775650),  # Fratte
    "S09750": (40.916940, 14.456540),  # Marigliano
    "S09751": (40.852870, 14.480640),  # Ottaviano
    "S09753": (40.814160, 14.497270),  # Terzigno
    "S11508": (40.606900, 16.984460),  # Palagianello
    "N00221": (45.892040, 10.190790),  # Boario Terme
    "NC001431": (40.854170, 14.171650),  # La Trencia
    "NC001432": (40.859840, 14.380190),  # Pollena Trocchia
    "NC001692": (46.238970, 11.062260),  # Masi di Vigo
    "NC001704": (40.910180, 14.365410),  # Talona
    "NC001513": (40.871480, 14.058850),  # Licola
    "NC001655": (40.842920, 14.206530),  # Piave: era dopo Soccavo
    "NC001397": (40.851020, 14.333340),  # Ponticelli
    "NC001587": (46.151300, 8.887310),  # Quartino
    "NC001457": (46.262780, 11.059770),  # Denno
    "NC000295": (40.781890, 15.961300),  # Oppido Lucano
    "NC001086": (40.739260, 15.854230),  # Pietragalla FAL
}
# Codici di Trenitalia che nel catalogo sono attaccati alla stazione accanto, o che l'archivio mette troppo lontano per essere riconosciuti.
CODICI = {"830006705": "S06704", "830012809": "S12809", "830009043": "S09043"}  # Borgo San Lorenzo Rimorelli, Assemini Carmine, Casalnuovo
# Più di così e il posto del catalogo e quello dell'archivio non sono lo stesso: si scrive nel rapporto.
POSTO_DIVERSO_KM = 0.7
MASSIMA_DIFFERENZA_SOSTA = 20
CODICE_VIAGGIATRENO = re.compile(r"S\d{5}", re.ASCII)
UIC = re.compile(r"(\d{8})$", re.ASCII)
# Il tipo di treno SNCF sta nel nome della fermata: «StopPoint:OCETGV INOUI-87756056».
SNCF_SIGLE = (("TGV", "TGV"), ("OUIGO", "OUIGO"), ("INTERCITES", "INT"), ("Train TER", "TER"), ("Navette", "TER"))


def dentro(lat, lon, poligono):
    """Vero se il punto è nel poligono [[lat, lon], …]."""
    si, j = False, len(poligono) - 1
    for i, (a, o) in enumerate(poligono):
        a2, o2 = poligono[j]
        if (a > lat) != (a2 > lat) and lon < (o2 - o) * (lat - a) / (a2 - a) + o:
            si = not si
        j = i
    return si


def epoca(aaaammgg):
    d = datetime.date(int(aaaammgg[0:4]), int(aaaammgg[4:6]), int(aaaammgg[6:8]))
    return (d - datetime.date(1970, 1, 1)).days


def minuti(ora):
    parti = (ora or "").strip().split(":")
    if len(parti) < 2 or not parti[0].isdigit() or not parti[1].isdigit():
        return None
    return int(parti[0]) * 60 + int(parti[1])


def secondi(ora):
    parti = (ora or "").strip().split(":")
    if len(parti) != 3 or not all(p.isdigit() for p in parti):
        return None
    return int(parti[0]) * 3600 + int(parti[1]) * 60 + int(parti[2])


def km(lat1, lon1, lat2, lon2):
    p1, p2 = math.radians(lat1), math.radians(lat2)
    a = math.sin((p2 - p1) / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(math.radians(lon2 - lon1) / 2) ** 2
    return 2 * 6371.0 * math.asin(math.sqrt(min(max(a, 0.0), 1.0)))


def numero_decimale(testo, minimo, massimo):
    try:
        x = float(testo)
    except (TypeError, ValueError):
        return None
    return x if minimo <= x <= massimo and not math.isnan(x) else None


def tabella(archivio, nome):
    if nome not in archivio.namelist():
        return
    info = archivio.getinfo(nome)
    if info.file_size > LIMITE_BYTE:
        raise ValueError(f"{nome}: troppo grande ({info.file_size} byte)")
    with archivio.open(nome) as f:
        yield from csv.DictReader(io.TextIOWrapper(f, encoding="utf-8-sig", newline=""))


# --- Nomi delle stazioni, come Binario (build_ios_gtfs_schedule.py) ------------------------------------------------

STAZIONE_DI = re.compile(r"\bstazione(?:\s+di)?\s+(.+)$", re.IGNORECASE | re.ASCII)
BINARIO_IN_FONDO = re.compile(r"\s+[0-9]{1,2}[A-Za-z]?$", re.ASCII)
PAESE_IN_FONDO = re.compile(r"\s*\((?:I|IT|CH|A|AT|F|FR|D|DE|SLO|HR)\)$", re.IGNORECASE | re.ASCII)
STAZIONE_IN_FONDO = re.compile(r"\s+(?:stazione|bahnhof|bhf)$", re.IGNORECASE | re.ASCII)
HBF = re.compile(r"\bHbf\b\.?", re.IGNORECASE | re.ASCII)
SIGLA_LINEA = re.compile(r"[a-z][0-9]{1,2}|fs", re.IGNORECASE | re.ASCII)


def normalizza(testo):
    ascii_ = unicodedata.normalize("NFKD", testo).encode("ascii", "ignore").decode("ascii").casefold()
    return " ".join(re.findall(r"[a-z0-9]+", ascii_))


def varianti(nome):
    pulito = nome.strip()
    if not pulito:
        return []
    base = [pulito]
    m = STAZIONE_DI.search(pulito)
    if m and m.group(1).strip():
        base.append(m.group(1).strip())
    if "," in pulito and pulito.split(",", 1)[1].strip():
        base.append(pulito.split(",", 1)[1].strip())
    tutte = []
    for v in base:
        senza = STAZIONE_IN_FONDO.sub("", PAESE_IN_FONDO.sub("", BINARIO_IN_FONDO.sub("", v))).strip()
        for c in (v, senza, HBF.sub("Hauptbahnhof", senza)):
            if c and c not in tutte:
                tutte.append(c)
    return tutte


def _maiuscola(parola):
    out, su = [], True
    for c in parola:
        t = c.title()
        out.append(t if su and c.isalpha() and len(t) == 1 else c)
        if c.isalpha():
            su = False
        if c in "'’-":
            su = True
    return "".join(out)


def nome_leggibile(nome):
    """Il nome di una fermata che il catalogo non conosce: «Innsbruck Centrale» per «Innsbruck, Stazione di Innsbruck
    Centrale 1», «Campi» per «CAMPI/» (StopNameCase.display e displayName di Binario)."""
    pulito = nome.strip()
    m = STAZIONE_DI.search(pulito)
    if m and m.group(1).strip():
        pulito = m.group(1).strip()
    pulito = BINARIO_IN_FONDO.sub("", pulito).strip() or nome.strip()
    pulito = re.sub(r"\s*\(x+\)$", "", pulito.rstrip("/").strip(), flags=re.IGNORECASE)  # «Albergo (Xxx)» della TFT
    lettere = "".join(c for c in pulito if c.isalpha())
    if not lettere or (lettere != lettere.upper() and lettere != lettere.lower()):
        return pulito
    parole = [p for p in pulito.replace("/", " ").split(" ") if p]
    return " ".join(p.upper() if SIGLA_LINEA.fullmatch(p) else _maiuscola(p.lower()) for p in parole)


class Identita:
    __slots__ = ("id", "codificata", "lat", "lon", "nome")

    def __init__(self, stazione, lat, lon):
        self.id = stazione["id"]
        self.codificata = bool(stazione.get("railwayCode") or stazione.get("trenitaliaLocationId"))
        self.lat, self.lon = lat, lon
        nome = stazione["name"]
        if "tutte" in nome.lower():  # «Bari ( Tutte Le Stazioni )»: il nome della stazione è fra gli alias
            nome = next((x for x in stazione.get("aliases", []) if "tutte" not in x.lower() and not x.isupper()), TUTTE.sub("", nome))
        self.nome = NOMI.get(self.id, nome)

    def preferenza(self):
        return (0 if self.codificata else 1, self.id)


class Catalogo:
    """Il catalogo curato di Binario e le sue regole (CatalogStationMatcher, GtfsStationCodeIndex)."""

    def __init__(self):
        dati = json.load(open(os.path.join(QUI, "stazioni_curato.json"), encoding="utf-8"))
        self.stazioni = {s["id"]: s for s in dati["stations"]}
        self.per_id = {}
        self.per_nome = defaultdict(dict)  # nome normalizzato → id → (identità, nome canonico?)
        self.posizioni_nome = defaultdict(list)
        canoniche = []
        for s in dati["stations"]:
            lat, lon = s.get("latitude"), s.get("longitude")
            ha_posizione = isinstance(lat, (int, float)) and isinstance(lon, (int, float))
            if s["id"] in POSIZIONI:
                (lat, lon), ha_posizione = POSIZIONI[s["id"]], True
                s["latitude"], s["longitude"] = lat, lon
            identita = Identita(s, float(lat) if ha_posizione else None, float(lon) if ha_posizione else None)
            self.per_id[s["id"]] = identita
            for candidato in (s["name"], *s.get("aliases", [])):
                for n in dict.fromkeys((normalizza(candidato), normalizza(HBF.sub("Hauptbahnhof", candidato)))):
                    if n:
                        self.posizioni_nome[n].append((identita.lat, identita.lon) if ha_posizione else None)
            if not ha_posizione:
                continue
            canonico = normalizza(s["name"])
            if canonico:
                canoniche.append((tuple(canonico.split(" ")), identita))
            for i, candidato in enumerate((s["name"], *s.get("aliases", []))):
                for n in dict.fromkeys((normalizza(candidato), normalizza(HBF.sub("Hauptbahnhof", candidato)))):
                    if n:
                        prima = self.per_nome[n].get(s["id"])
                        self.per_nome[n][s["id"]] = (identita, i == 0 or (prima is not None and prima[1]))
        # Doppioni vicini con lo stesso nome: vince quello con i codici (identity_preference).
        per_canonico = defaultdict(list)
        for parole, identita in canoniche:
            per_canonico[parole].append(identita)
        meglio = {}
        for gruppo in per_canonico.values():
            for identita in gruppo:
                vicine = [o for o in gruppo if km(identita.lat, identita.lon, o.lat, o.lon) <= 1.0]
                migliore = min(vicine, key=Identita.preferenza)
                if migliore.id != identita.id and migliore.codificata:
                    meglio[identita.id] = migliore
        self.preferita = {}
        for sid, bersaglio in meglio.items():
            visti = {sid}
            while bersaglio.id in meglio and bersaglio.id not in visti:
                visti.add(bersaglio.id)
                bersaglio = meglio[bersaglio.id]
            self.preferita[sid] = bersaglio
        self.per_prefisso = defaultdict(list)
        for parole, identita in canoniche:
            if len(parole) > 1:
                self.per_prefisso[parole[0]].append((parole, identita))
        # Codici Trenitalia e Italo.
        per_luogo, per_codice = defaultdict(list), defaultdict(list)
        for s in dati["stations"]:
            if s.get("trenitaliaLocationId"):
                per_luogo[s["trenitaliaLocationId"].strip()].append(s)
            if s.get("railwayCode"):
                per_codice[s["railwayCode"].strip()].append(s)
        self.per_luogo = {k: v[0] for k, v in per_luogo.items() if len(v) == 1}
        self.per_codice = {k: v[0] for k, v in per_codice.items() if len(v) == 1}
        italo = json.load(open(os.path.join(QUI, "italo_codici.json"), encoding="utf-8"))
        self.italo = {c["code"]: c["catalogueId"] for c in italo["codes"]}

    def pref(self, identita):
        return self.preferita.get(identita.id, identita)

    @staticmethod
    def entro(s, lat, lon, massimo):
        if lat is None or s.get("latitude") is None:
            return True
        return km(lat, lon, s["latitude"], s["longitude"]) <= massimo

    def per_codice_pack(self, schema, codice, lat, lon):
        codice = (codice or "").strip()
        if not codice:
            return None
        s = None
        if schema == "italo":
            s = self.stazioni.get(self.italo.get(codice))
        elif schema == "uic":
            # 83 è l'Italia: poi le cinque cifre di ViaggiaTreno e una di controllo («83045013» → S04501). Le stazioni
            # francesi più grandi, che nel catalogo hanno un altro nome, sono elencate nel pack.
            u = UIC.search(codice)
            if u and u.group(1).startswith("83"):
                s = self.per_codice.get("S" + u.group(1)[2:7])
                if s and not self.entro(s, lat, lon, 10.0):
                    s = None
        elif schema == "trenitalia" and len(codice) == 9 and codice.isdigit():
            s = self.stazioni.get(CODICI.get(codice))
            if s:
                return self.per_id[s["id"]]
            s = self.per_luogo.get(codice)
            if not (s and self.entro(s, lat, lon, 10.0)):
                s = None
                if codice.startswith("8300"):
                    c = self.per_codice.get("S" + codice[4:])
                    if c and (not c.get("trenitaliaLocationId") or c["trenitaliaLocationId"] == codice) and self.entro(c, lat, lon, 3.0):
                        s = c
        return self.pref(self.per_id[s["id"]]) if s else None

    def per_nome_fermata(self, nome, lat, lon):
        if lat is None or lon is None:
            return None
        n = normalizza(nome)
        trovata = self._cerca(n, lat, lon, True) or self._cerca(n, lat, lon, False)
        if trovata:
            return trovata
        altri = [x for v in varianti(nome)[1:] if (x := normalizza(v)) and x != n]
        for codificata in (True, False):
            for v in dict.fromkeys(altri):
                trovata = self._cerca(v, lat, lon, codificata)
                if trovata:
                    return trovata
        return None

    def _cerca(self, n, lat, lon, codificata):
        if not n:
            return None
        verificate = {}
        for identita, canonico in self.per_nome.get(n, {}).values():
            if identita.codificata == codificata and km(lat, lon, identita.lat, identita.lon) <= (10.0 if canonico else VICINO_STESSO_NOME_KM):
                p = self.pref(identita)
                verificate[p.id] = p
        if not verificate and not self._altra_con_nome(n, lat, lon):
            parole = tuple(n.split(" "))
            for candidate, identita in self.per_prefisso.get(parole[0], ()):
                if (identita.codificata == codificata and len(candidate) > len(parole) and candidate[:len(parole)] == parole
                        and km(lat, lon, identita.lat, identita.lon) <= INIZIO_NOME_KM):
                    p = self.pref(identita)
                    verificate[p.id] = p
        return next(iter(verificate.values())) if len(verificate) == 1 else None

    def _altra_con_nome(self, n, lat, lon):
        return any(p is None or km(lat, lon, p[0], p[1]) <= 10.0 for p in self.posizioni_nome.get(n, ()))


# --- Numero e sigla delle corse --------------------------------------------------------------------------------------

TRENORD = re.compile(r"([A-Za-z]+)[_\s]*\d*\s+-\s+(\d+)")
SIGLA_NUMERO = re.compile(r"([A-Za-z]+)\s*(\d+)")


def numero_e_sigla(corsa, linea, pack, modo):
    breve = (corsa.get("trip_short_name") or "").strip()
    categoria, numero = None, -1
    if breve.isdigit():
        numero = int(breve)
    elif m := TRENORD.fullmatch(breve):
        categoria, numero = m.group(1).upper(), int(m.group(2))
    elif m := SIGLA_NUMERO.fullmatch(breve):
        categoria, numero = m.group(1).upper(), int(m.group(2))
    elif (corsa.get("trip_headsign") or "").strip().isdigit():
        numero = int(corsa["trip_headsign"].strip())
    if numero > 2_000_000_000:
        numero = -1
    if modo == 1:
        return numero, "BUS"
    if pack.get("sigla"):
        return numero, pack["sigla"]
    if categoria in CATEGORIE:
        return numero, categoria
    dalla_linea = (linea.get("route_short_name") or "").strip()
    dalla_linea = dalla_linea.split("_", 1)[1] if "_" in dalla_linea else dalla_linea
    if dalla_linea.upper() in CATEGORIE or pack.get("codici") == "trenitalia":
        return numero, dalla_linea.upper() or "REG"
    return numero, "REG"


# --- Copie degli itinerari (Italo): build_ios_gtfs_schedule.itinerary_copies_of_day ----------------------------------

class Giro:
    def __init__(self, tid, ordine, numero, righe, bit):
        self.tid, self.ordine, self.numero, self.bit = tid, ordine, numero, bit
        self.fermate = [r[1] for r in righe]
        self.arrivi = [r[2] for r in righe]
        self.partenze = [r[3] for r in righe]
        self.proprio = False

    def dentro(self, altro):
        n = len(self.fermate)
        for o in range(len(altro.fermate) - n + 1):
            if all(self.fermate[i] == altro.fermate[o + i]
                   and (i == 0 or self.arrivi[i] == altro.arrivi[o + i])
                   and (i == n - 1 or abs(self.partenze[i] - altro.partenze[o + i]) <= MASSIMA_DIFFERENZA_SOSTA)
                   for i in range(n)):
                return o
        return -1


def coppie(giri):
    per_tratto = defaultdict(list)
    for i, g in enumerate(giri):
        for k in range(1, len(g.fermate)):
            lista = per_tratto[(g.fermate[k - 1], g.fermate[k], g.arrivi[k])]
            if not lista or lista[-1] != i:
                lista.append(i)
    viste = {}
    for chiave in sorted(per_tratto):
        lista = per_tratto[chiave]
        for a in range(len(lista)):
            for b in range(a + 1, len(lista)):
                viste.setdefault((min(lista[a], lista[b]), max(lista[a], lista[b])), None)
    return list(viste)


def tenuta_prima(tenuta, copia):
    if tenuta.proprio != copia.proprio:
        return tenuta.proprio
    if tenuta.proprio and tenuta.numero != copia.numero:
        return False
    if len(tenuta.fermate) != len(copia.fermate):
        return len(tenuta.fermate) > len(copia.fermate)
    return tenuta.ordine < copia.ordine


def togli_copie(giri):
    """Allinea le partenze delle copie (la più tarda) e restituisce, per ogni copia, i bit dei giorni da togliere."""
    elenco = coppie(giri)
    for a, b in elenco:
        dentro, fuori = (giri[a], giri[b]) if len(giri[a].fermate) <= len(giri[b].fermate) else (giri[b], giri[a])
        o = dentro.dentro(fuori)
        if o < 0:
            continue
        for k in range(len(dentro.fermate) - 1):
            tardi = max(dentro.partenze[k], fuori.partenze[o + k])
            if tardi > dentro.arrivi[k + 1]:
                continue
            dentro.partenze[k] = fuori.partenze[o + k] = tardi
    primo = {}
    for g in giri:
        inizio = (g.partenze[0], g.fermate[0])
        if g.numero not in primo or inizio < primo[g.numero]:
            primo[g.numero] = inizio
    for g in giri:
        g.proprio = primo[g.numero] == (g.partenze[0], g.fermate[0])
    togliere = {}
    for a, b in elenco:
        for copia, tenuta in ((giri[a], giri[b]), (giri[b], giri[a])):
            if tenuta_prima(tenuta, copia) and copia.dentro(tenuta) >= 0:
                giorni = togliere.setdefault(copia.tid, bytearray(len(copia.bit)))
                for i, x in enumerate(tenuta.bit):
                    giorni[i] |= x
    return togliere


# --- L'indice --------------------------------------------------------------------------------------------------------

class Indice:
    def __init__(self, giorno_zero, giorni):
        self.giorno_zero, self.giorni = giorno_zero, giorni
        self.larghezza = (giorni + 7) // 8
        self.stringhe, self.posizione = [], {}
        self.pack, self.nodi, self.nodo_di = [], [], {}
        self.servizi, self.servizio_di_bit = [], {}
        self.corse = []
        self.f_nodo, self.f_arrivo, self.f_partenza, self.f_flag = [], [], [], []

    def segna(self):
        return (len(self.pack), len(self.nodi), len(self.corse), len(self.f_nodo), len(self.servizi))

    def torna(self, stato):
        """Toglie quello che un pack non finito aveva aggiunto."""
        pack, nodi, corse, fermate, servizi = stato
        del self.pack[pack:]
        for chiave in [k for k, v in self.nodo_di.items() if v >= nodi]:
            del self.nodo_di[chiave]
        del self.nodi[nodi:]
        del self.corse[corse:]
        for lista in (self.f_nodo, self.f_arrivo, self.f_partenza, self.f_flag):
            del lista[fermate:]
        for chiave in [k for k, v in self.servizio_di_bit.items() if v >= servizi]:
            del self.servizio_di_bit[chiave]
        del self.servizi[servizi:]

    def s(self, testo):
        testo = testo or ""
        if testo not in self.posizione:
            self.posizione[testo] = len(self.stringhe)
            self.stringhe.append(testo)
        return self.posizione[testo]

    def nodo(self, chiave, codice, nome, lat, lon):
        if chiave not in self.nodo_di:
            self.nodo_di[chiave] = len(self.nodi)
            cambio = CAMBIO_GRANDI_NODI if codice in GRANDI_NODI else CAMBIO_MINUTI
            self.nodi.append([self.s(codice), self.s(nome), lat, lon, cambio])
        n = self.nodi[self.nodo_di[chiave]]
        # Il primo archivio non sapeva dov'è: vale il primo che lo dice.
        if n[2] is None and lat is not None and lon is not None:
            n[2], n[3] = lat, lon
        return self.nodo_di[chiave]

    def senza_orario(self, voce, catalogo):
        """Le stazioni di un'impresa che non pubblica l'orario ([voce] di «senzaOrario» in pack.json): nodi senza treni, con
        il cambio a 0. L'app sa così che lì i treni ci sono, e li chiede a lefrecce.it."""
        zona, fuori, quante = voce["zona"], re.compile(voce["escluse"], re.IGNORECASE), 0
        for s in catalogo.stazioni.values():
            i = catalogo.per_id[s["id"]]
            if (i.id in self.nodo_di or i.lat is None or i.lon is None or not CODICE_VIAGGIATRENO.fullmatch(i.id)
                    or fuori.search(i.nome) or not dentro(i.lat, i.lon, zona)):
                continue
            self.nodo(i.id, i.id, i.nome, i.lat, i.lon)
            self.nodi[-1][4] = 0
            quante += 1
        print(f"{voce['nome']}: orario non pubblicato, {quante} stazioni senza treni")

    def servizio(self, bit):
        chiave = bytes(bit)
        if chiave not in self.servizio_di_bit:
            self.servizio_di_bit[chiave] = len(self.servizi)
            self.servizi.append(chiave)
        return self.servizio_di_bit[chiave]

    def prolunga(self, pack, archivio, linee, bit, zero, quanti):
        """Porta i bit dei servizi ai giorni dell'indice; per una ferrovia del posto aggiunge i giorni dopo la fine dell'orario
        pubblicato (calendario.py) e restituisce l'ultimo giorno pubblicato davvero, altrimenti None."""
        interi = {s: int.from_bytes(b, "little") for s, b in bit.items()}
        ultimo = None
        if pack.get("locale"):
            corse = [0] * quanti
            for r in tabella(archivio, "trips.txt"):
                g = interi.get(r.get("service_id"), 0) if r.get("route_id") in linee else 0
                while g:
                    corse[(g & -g).bit_length() - 1] += 1
                    g &= g - 1
            if any(corse):
                tutti = [datetime.date(1970, 1, 1) + datetime.timedelta(days=zero + i) for i in range(quanti)]
                # In mezzo si crede alla fonte: un treno in meno dichiarato vale più di uno copiato da un altro giorno.
                fine, copie, _ = modelli_dei_giorni(corse, tutti, rifai=False)
                copie = {n: k for n, k in copie.items() if PASSATO <= n <= fine + PROLUNGA}
                for s, g in interi.items():
                    for n, k in copie.items():
                        g = g & ~(1 << n) | (g >> k & 1) << n
                    interi[s] = g
                ultimo = zero + fine
                if any(n > fine for n in copie):
                    print(f"{pack['id']}: orario pubblicato fino al {tutti[fine]}, poi indicativo")
        for s, g in interi.items():
            bit[s] = bytearray((g >> PASSATO & (1 << self.giorni) - 1).to_bytes(self.larghezza, "little"))
        return ultimo

    def aggiungi(self, pack, percorso, catalogo):
        archivio = zipfile.ZipFile(percorso)
        if sum(i.file_size for i in archivio.infolist()) > 4 * LIMITE_BYTE:
            raise ValueError(f"{pack['id']}: archivio troppo grande")
        indice_pack = len(self.pack)
        # Linee: quelle scelte («linee», che la fonte segna come bus), o le ferroviarie (e i bus dell'impresa).
        con_bus = bool(pack.get("bus"))
        scelte = set(pack.get("linee", []))
        linee = {}
        for r in tabella(archivio, "routes.txt"):
            try:
                tipo = int((r.get("route_type") or "-1").strip())
            except ValueError:
                continue
            if scelte:
                if r.get("route_id") in scelte:
                    linee[r["route_id"]] = (0, r)
            elif tipo in FERROVIARI:
                linee[r["route_id"]] = (0, r)
            elif tipo in BUS and con_bus:
                linee[r["route_id"]] = (1, r)
        # Servizi: bit per giorno, da [PASSATO] giorni prima.
        bit = {}
        zero, quanti = self.giorno_zero - PASSATO, self.giorni + PASSATO

        def segna(servizio, giorno, acceso):
            i = giorno - zero
            if not 0 <= i < quanti:
                return
            b = bit.setdefault(servizio, bytearray((quanti + 7) // 8))
            if acceso:
                b[i // 8] |= 1 << (i % 8)
            else:
                b[i // 8] &= ~(1 << (i % 8)) & 0xFF
        giorni_settimana = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]
        for r in tabella(archivio, "calendar.txt"):
            inizio, fine = epoca(r["start_date"]), epoca(r["end_date"])
            for g in range(max(inizio, zero), min(fine, zero + quanti - 1) + 1):
                if r.get(giorni_settimana[(g + 3) % 7]) == "1":  # 1970-01-01 era giovedì
                    segna(r["service_id"], g, True)
        for r in tabella(archivio, "calendar_dates.txt"):
            segna(r["service_id"], epoca(r["date"]), r.get("exception_type") == "1")
        pubblicato = self.prolunga(pack, archivio, linee, bit, zero, quanti)
        # Corse.
        corse = {}
        for ordine, r in enumerate(tabella(archivio, "trips.txt")):
            linea = linee.get(r.get("route_id"))
            b = bit.get(r.get("service_id"))
            if linea is None or b is None or not any(b):
                continue
            modo, riga_linea = linea
            numero, sigla = numero_e_sigla(r, riga_linea, pack, modo)
            verso = (r.get("trip_headsign") or "").strip()
            corse[r["trip_id"]] = [ordine, bytearray(b), modo, numero, sigla, "" if verso.isdigit() else verso]
        if pack.get("zona"):
            corse = self.della_zona(archivio, pack["zona"], corse)
        orari = defaultdict(list)
        for r in tabella(archivio, "stop_times.txt"):
            if r["trip_id"] not in corse:
                continue
            a, p = minuti(r.get("arrival_time")), minuti(r.get("departure_time"))
            if a is None and p is None:
                continue
            flag = (1 if (r.get("pickup_type") or "").strip() == "1" else 0) | (2 if (r.get("drop_off_type") or "").strip() == "1" else 0)
            orari[r["trip_id"]].append(
                (int(r["stop_sequence"]), r["stop_id"], a if a is not None else p, p if p is not None else a, flag)
            )
        # Fermate: prima il codice (Trenitalia, Italo), poi il nome con i suffissi del pack, poi il nome, poi la madre.
        # Solo le fermate dove passano le corse tenute (e le loro stazioni madri): non le fermate dei bus.
        fermate = {r["stop_id"]: r for r in tabella(archivio, "stops.txt")}
        usate = {x[1] for righe in orari.values() for x in righe}
        usate |= {fermate[sid].get("parent_station") for sid in usate if sid in fermate and fermate[sid].get("parent_station")}
        fermate = {sid: r for sid, r in fermate.items() if sid in usate}
        uic = pack["codici"] == "uic"
        if uic:
            for tid, righe in orari.items():
                sigle = {nome for x in righe for inizio, nome in SNCF_SIGLE if "OCE" + inizio in x[1]}
                # «Car TER»: il treno che quel giorno è un autobus.
                if any("OCECar" in x[1] for x in righe):
                    corse[tid][2], corse[tid][4] = 1, "BUS"
                elif sigle:
                    corse[tid][4] = min(sigle)
        scelte_a_mano = {k: catalogo.pref(catalogo.per_id[v]) for k, v in pack.get("stazioni", {}).items() if v in catalogo.per_id}
        identita, per_codice = {}, 0
        nomi = pack.get("nomi", {})
        for sid, r in fermate.items() if pack.get("catalogo", True) else ():
            lat = numero_decimale(r.get("stop_lat"), -90, 90)
            lon = numero_decimale(r.get("stop_lon"), -180, 180)
            trovata = None
            if pack["codici"] == "catalogo" and r.get("stop_code") in catalogo.per_id:
                trovata = catalogo.pref(catalogo.per_id[r["stop_code"]])
                per_codice += 1
            if pack["codici"] in ("trenitalia", "italo"):
                madre = fermate.get(r.get("parent_station", ""), r)
                trovata = catalogo.per_codice_pack(pack["codici"], r.get("stop_code") or madre.get("stop_code"), lat, lon)
                per_codice += trovata is not None
            if uic:
                codice = UIC.search(sid)
                trovata = scelte_a_mano.get(codice.group(1)) if codice else None
                trovata = trovata or catalogo.per_codice_pack("uic", sid, lat, lon)
                per_codice += trovata is not None
            for suffisso in pack.get("suffissi", []):
                trovata = trovata or catalogo.per_nome_fermata(f"{r.get('stop_name', '')} {suffisso}", lat, lon)
            trovata = trovata or catalogo.per_nome_fermata(r.get("stop_name", ""), lat, lon)
            if trovata:
                identita[sid] = trovata
        for sid, r in fermate.items():
            madre = r.get("parent_station", "")
            if sid in identita or madre not in identita or (r.get("location_type") or "0") not in ("0", "4"):
                continue
            if (fermate.get(madre, {}).get("location_type") or "") != "1":
                continue
            m = identita[madre]
            lat = numero_decimale(r.get("stop_lat"), -90, 90)
            lon = numero_decimale(r.get("stop_lon"), -180, 180)
            if lat is None or (m.lat is not None and km(lat, lon, m.lat, m.lon) <= MADRE_KM):
                identita[sid] = m
        nodo_fermata, lontane = {}, {}
        for sid, r in fermate.items():
            if (r.get("location_type") or "0") not in ("0", ""):
                continue
            if sid in identita:
                i = identita[sid]
                lat = numero_decimale(r.get("stop_lat"), -90, 90)
                lon = numero_decimale(r.get("stop_lon"), -180, 180)
                # Se il catalogo non sa dov'è, lo dice l'archivio: a latitudine zero nessuna stazione è vicina a niente.
                nodo_fermata[sid] = self.nodo(i.id, i.id, i.nome, *((lat, lon) if i.lat is None and lat and lon else (i.lat, i.lon)))
                if i.lat is not None and lat and lon and (d := km(lat, lon, i.lat, i.lon)) > POSTO_DIVERSO_KM:
                    lontane[i.id] = f"{i.nome} ({i.id}, {r.get('stop_code') or sid}: {d:.1f} km, nell'archivio {lat:.5f} {lon:.5f})"
                continue
            madre = fermate.get(r.get("parent_station", "")) or r
            lat = numero_decimale(madre.get("stop_lat"), -90, 90)
            lon = numero_decimale(madre.get("stop_lon"), -180, 180)
            chiave = pack["id"] + ":" + madre["stop_id"]
            if uic and (codice := UIC.search(madre["stop_id"])):
                chiave = "fr:" + codice.group(1)
            nome = nomi.get(madre["stop_id"]) or nome_leggibile(madre.get("stop_name") or r.get("stop_name", ""))
            nodo_fermata[sid] = self.nodo(chiave, chiave, nome, lat, lon)
        if lontane:
            print(f"  {pack['id']}: posti diversi da quelli del catalogo: {'; '.join(sorted(lontane.values())[:80])}")
        # Due fermate di seguito che finiscono sulla stessa stazione: di solito sono due stazioni con lo stesso nome.
        doppie = defaultdict(int)
        for righe in orari.values():
            in_fila = [x[1] for x in sorted(righe) if x[1] in nodo_fermata]
            for x, y in zip(in_fila, in_fila[1:]):
                if x != y and nodo_fermata[x] == nodo_fermata[y]:
                    doppie[x, y] += 1
        for (x, y), volte in sorted(doppie.items(), key=lambda v: -v[1])[:20]:
            print(f"  {pack['id']}: due fermate di seguito nella stessa stazione, {volte} corse: "
                  + " e ".join(f"{fermate[s].get('stop_name')} [{s} {fermate[s].get('stop_code') or ''} {fermate[s].get('stop_lat')} {fermate[s].get('stop_lon')}]" for s in (x, y))
                  + f" → {self.stringhe[self.nodi[nodo_fermata[x]][0]]}")
        # Le righe passano dalla fermata del pack al nodo dell'indice.
        for tid in list(orari):
            righe = sorted((q, nodo_fermata[sid], a, p, f) for q, sid, a, p, f in orari[tid] if sid in nodo_fermata)
            orari[tid] = righe
        # Corse a frequenza (Genova–Casella): una corsa per ogni partenza.
        for r in tabella(archivio, "frequencies.txt"):
            tid = r.get("trip_id")
            if tid not in orari or tid not in corse:
                continue
            inizio, fine = secondi(r.get("start_time")), secondi(r.get("end_time"))
            passo = int(r.get("headway_secs") or 0)
            if inizio is None or fine is None or passo < 60:
                continue
            modello = orari[tid]
            for k, t in enumerate(range(inizio, fine, passo)):
                spostamento = t // 60 - modello[0][3]
                nuovo = f"{tid}#{k}"
                orari[nuovo] = [(q, n, a + spostamento, p + spostamento, f) for q, n, a, p, f in modello]
                corse[nuovo] = list(corse[tid])
            orari[tid] = []
        # Copie degli itinerari commerciali (Italo).
        if pack.get("copie"):
            giri = [Giro(tid, corse[tid][0], corse[tid][3], righe, corse[tid][1]) for tid, righe in orari.items() if len(righe) >= 2]
            togliere = togli_copie(giri)
            for g in giri:
                righe = orari[g.tid]
                orari[g.tid] = [(q, n, a, g.partenze[k], f) for k, (q, n, a, p, f) in enumerate(righe)]
            tolte = 0
            for tid, giorni in togliere.items():
                b = corse[tid][1]
                for i in range(len(b)):
                    b[i] &= ~giorni[i] & 0xFF
                tolte += not any(b)
            print(f"  {pack['id']}: {len(togliere)} corse copia di un'altra, {tolte} tolte del tutto")
        ultimo = self.giorno_zero
        quante = 0
        for tid, righe in orari.items():
            ordine, b, modo, numero, sigla, verso = corse[tid]
            if len(righe) < 2 or not any(b):
                continue
            quante += 1
            if not verso:
                verso = self.stringhe[self.nodi[righe[-1][1]][1]]
            prima = len(self.f_nodo)
            for _, nodo, a, p, flag in righe:
                self.f_nodo.append(nodo)
                self.f_arrivo.append(a)
                self.f_partenza.append(p)
                self.f_flag.append(flag)
            self.corse.append((self.servizio(b), indice_pack, modo, numero, self.s(sigla), self.s(verso), prima, len(righe)))
            for i in range(self.giorni - 1, -1, -1):
                if b[i // 8] >> (i % 8) & 1:
                    ultimo = max(ultimo, self.giorno_zero + i)
                    break
        ultimo = pubblicato if pubblicato is not None else ultimo
        self.pack.append((self.s(pack["id"]), self.s(pack["nome"]), self.s(pack["attribuzione"]), ultimo, 1 if pack.get("locale") else 0))
        usate = {n for sid, n in nodo_fermata.items()}
        legate = {n for sid, n in nodo_fermata.items() if sid in identita}
        print(f"{pack['id']}: {quante} corse, {len(legate)} stazioni del catalogo su {len(usate)} ({per_codice} fermate per codice), "
              f"ultimo giorno {datetime.date(1970, 1, 1) + datetime.timedelta(days=ultimo)}")
        if pack.get("locale"):
            sciolte = sorted({self.stringhe[self.nodi[n][1]] for n in usate - legate})
            if sciolte:
                print(f"  fuori catalogo: {', '.join(sciolte[:12])}{' …' if len(sciolte) > 12 else ''}")

    @staticmethod
    def della_zona(archivio, riquadri, corse):
        """Le corse che fermano almeno una volta nei riquadri [sud, ovest, nord, est]."""
        dentro = set()
        for r in tabella(archivio, "stops.txt"):
            lat = numero_decimale(r.get("stop_lat"), -90, 90)
            lon = numero_decimale(r.get("stop_lon"), -180, 180)
            if lat is not None and lon is not None and any(s <= lat <= n and o <= lon <= e for s, o, n, e in riquadri):
                dentro.add(r["stop_id"])
        tenute = {r["trip_id"] for r in tabella(archivio, "stop_times.txt") if r.get("stop_id") in dentro}
        return {tid: c for tid, c in corse.items() if tid in tenute}

    def percorsi_a_piedi(self):
        """Fra nodi entro PIEDI_METRI: minuti a 4,5 km/h arrotondati per eccesso, più il margine."""
        cella = PIEDI_METRI / 111_000.0
        griglia = defaultdict(list)
        posti = []
        for i, n in enumerate(self.nodi):
            if n[2] is None or n[3] is None:
                continue
            riga, colonna = math.floor(n[2] / cella), math.floor(n[3] * math.cos(math.radians(n[2])) / cella)
            griglia[(riga, colonna)].append(i)
            posti.append((i, riga, colonna))
        archi = []
        for i, riga, colonna in posti:
            for dr in (-1, 0, 1):
                for dc in (-1, 0, 1):
                    for j in griglia.get((riga + dr, colonna + dc), ()):
                        if j == i:
                            continue
                        metri = km(self.nodi[i][2], self.nodi[i][3], self.nodi[j][2], self.nodi[j][3]) * 1000.0
                        if metri <= PIEDI_METRI:
                            archi.append((i, j, math.ceil(metri / (PIEDI_KMH * 1000.0 / 60.0)) + PIEDI_MARGINE))
        archi.sort()
        return archi

    def scrivi(self, uscita):
        if len(self.nodi) >= 65535:
            raise SystemExit("troppi nodi per l'indice a 16 bit")
        piedi = self.percorsi_a_piedi()
        out = bytearray(b"MTO2")
        out += struct.pack("<iH", self.giorno_zero, self.giorni)
        out += struct.pack("<I", len(self.stringhe))
        for t in self.stringhe:
            b = t.encode("utf-8")[:65535]
            out += struct.pack("<H", len(b)) + b
        out += struct.pack("<H", len(self.pack))
        for p in self.pack:
            out += struct.pack("<IIIiB", *p)
        out += struct.pack("<I", len(self.nodi))
        for codice, nome, lat, lon, cambio in self.nodi:
            out += struct.pack("<IIiiB", codice, nome, int(round((lat or 0) * 1e6)), int(round((lon or 0) * 1e6)), cambio)
        out += struct.pack("<IH", len(self.servizi), self.larghezza)
        for b in self.servizi:
            out += b
        out += struct.pack("<I", len(self.corse))
        for c in self.corse:
            out += struct.pack("<IBBiIIIH", *c)
        n = len(self.f_nodo)
        out += struct.pack("<I", n)
        out += struct.pack(f"<{n}H", *self.f_nodo)
        out += struct.pack(f"<{n}H", *[min(max(x, 0), 65535) for x in self.f_arrivo])
        out += struct.pack(f"<{n}H", *[min(max(x, 0), 65535) for x in self.f_partenza])
        out += bytes(self.f_flag)
        out += struct.pack("<I", len(piedi))
        out += struct.pack(f"<{len(piedi)}H", *[a for a, _, _ in piedi])
        out += struct.pack(f"<{len(piedi)}H", *[b for _, b, _ in piedi])
        out += bytes(min(m, 255) for _, _, m in piedi)
        with open(uscita, "wb") as f:
            f.write(out)
        # Il manifesto che l'app legge per sapere se c'è un orario più nuovo (AggiornamentoOrario.kt).
        manifesto = {
            "formato": "MTO2", "sha256": hashlib.sha256(out).hexdigest(), "byte": len(out), "primoGiorno": self.giorno_zero,
            "data": datetime.date.today().isoformat(),
            "pack": {self.stringhe[p[0]]: (datetime.date(1970, 1, 1) + datetime.timedelta(days=p[3])).isoformat() for p in self.pack},
        }
        with open(os.path.splitext(uscita)[0] + ".json", "w", encoding="utf-8") as f:
            json.dump(manifesto, f, ensure_ascii=False, indent=2)
        print(f"orario: {len(self.nodi)} nodi, {len(self.corse)} corse, {n} fermate, {len(self.servizi)} servizi, "
              f"{len(piedi)} percorsi a piedi, {len(out)} byte")


def main():
    if len(sys.argv) < 3:
        raise SystemExit(__doc__)
    cartella, uscita = sys.argv[1], sys.argv[2]
    inizio = epoca(sys.argv[3]) if len(sys.argv) > 3 else (datetime.date.today() - datetime.date(1970, 1, 1)).days - 1
    os.makedirs(cartella, exist_ok=True)
    configurazione = json.load(open(os.path.join(QUI, "pack.json"), encoding="utf-8"))
    elenco = configurazione["pack"]
    catalogo = Catalogo()
    indice = Indice(inizio, GIORNI_MASSIMI)
    for pack in elenco:
        percorso = os.path.join(cartella, pack["id"] + ".zip")
        if not os.path.exists(percorso):
            print(f"{pack['id']}: archivio mancante, resta fuori")
            continue
        stato = indice.segna()
        try:
            indice.aggiungi(pack, percorso, catalogo)
        except (zipfile.BadZipFile, KeyError, ValueError, OSError, csv.Error, UnicodeDecodeError) as e:
            indice.torna(stato)
            print(f"{pack['id']}: archivio non leggibile ({type(e).__name__}), resta fuori")
    if not indice.pack:
        raise SystemExit("nessun archivio leggibile")
    dentro_ = {indice.stringhe[p[0]] for p in indice.pack}
    for voce in configurazione.get("senzaOrario", ()):
        if voce.get("pack") not in dentro_:
            indice.senza_orario(voce, catalogo)
    indice.scrivi(uscita)


if __name__ == "__main__":
    main()
