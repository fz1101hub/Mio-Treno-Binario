"""Scarica gli orari dei mezzi urbani da chi li pubblica e li riduce a pacchetti piccolissimi per «Porta a porta».

Uso (in CI, workflow «Orari delle città»; sempre con python3 -I, quello che si scarica sono dati non fidati):
    python3 -I tools/citta/costruisci_citta.py <cartella-archivi> <cartella-uscita> [--precedenti <cartella>] [--locale]

Per ogni città di citta.json scrive <uscita>/<id>.bin, con tutti i mezzi. Nell'app c'è solo «indice.json», che elenca i pacchetti
con riquadro, dove sono le fermate, peso, impronta e ultimo giorno: ogni telefono scarica le città che usa, la prima volta che
servono, e così il loro numero non pesa. «rapporto.md» dice com'è andata. Una
città che non si scarica o non passa i controlli tiene il pacchetto di prima (--precedenti), finché vale. Con --locale non si
scarica niente: valgono gli archivi già nella cartella.

Formato «MTU2»: la firma, u32 little endian con la lunghezza estratta, poi un flusso deflate (senza intestazione zlib) con,
in numeri a lunghezza variabile (7 bit per volta, prima i bassi; «z» = con segno, zigzag):
- primo giorno (dal 1970-01-01), numero di giorni;
- testi: quanti, poi lunghezza in byte e UTF-8;
- servizi: quanti, poi i byte dei giorni (un bit per giorno, prima i bassi);
- aziende: quante, poi nome (testo) e attribuzione (testo);
- linee: quante, poi modo (0 tram, 1 metro, 2 bus, 3 battello, 4 funicolare, 5 ascensore, 6 navetta), nome (testo), nome intero
  (testo, vuoto se è «modo + nome»), azienda, colore (0 = nessuno, altrimenti RGB + 1), ultimo giorno pubblicato (dal primo: dopo
  gli orari sono quelli dell'ultimo giorno uguale, quindi indicativi);
- fermate: quante, poi nome (testo), latitudine e longitudine in centomillesimi di grado (z, differenza dalla fermata prima);
- percorsi: quanti, poi linea, direzione (testo), numero di fermate, fermate (z, differenza dalla fermata prima), numero di
  profili; ogni profilo: i minuti fra una fermata e la successiva, il numero di gruppi di partenze, e per gruppo il servizio,
  quante partenze e i minuti dalla mezzanotte (il primo, poi le differenze).
Le corse che fanno lo stesso percorso con gli stessi tempi sono un profilo solo: di ognuna resta l'ora di partenza.

Dove l'azienda dice anche dove sono i mezzi («diretta» in citta.json), accanto c'è <id>.vivo, con i nomi che linee e fermate hanno
nel suo flusso GTFS-Realtime. Formato «MTV1»: la firma, la lunghezza e il deflate come sopra, poi quanti flussi e per ognuno: gli
indirizzi delle corse e delle posizioni e il nome di chi li dà (testi con la lunghezza davanti); quante linee, con il nome nel
flusso e il posto nel pacchetto; quante fermate, con il nome e il posto (differenza da quella prima). Vale solo con il suo pacchetto.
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
import time
import unicodedata
import zipfile
import zlib
from collections import defaultdict
from concurrent.futures import ProcessPoolExecutor

QUI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(QUI), "orari"))  # aggiorna_orari.py: lo scaricamento con i suoi limiti

sys.path.insert(0, QUI)

import aggiorna_orari as orari  # noqa: E402
import catalogo_nap  # noqa: E402
from calendario import modelli_dei_giorni  # noqa: E402

FORMATO = "MTU2"
GIORNI = 42
CELLA = 0.02  # gradi: due chilometri per uno e mezzo; la stessa in RetiUrbane.kt
# Per i giorni senza orario si guarda anche indietro.
PASSATO = 14
MASSIMO_ESTRATTO = 6 * 1024 * 1024 * 1024
TRAM, METRO, BUS, BATTELLO, FUNICOLARE, ASCENSORE, NAVETTA = range(7)
FERRO = {TRAM, METRO, FUNICOLARE, ASCENSORE, NAVETTA}
STESSO_NOME_METRI = 90.0
EPOCA = datetime.date(1970, 1, 1)


def modo(tipo):
    if tipo in (0, 5) or 900 <= tipo < 1000:
        return TRAM
    if tipo == 1 or 400 <= tipo < 500:
        return METRO
    if tipo in (3, 11) or 200 <= tipo < 300 or 700 <= tipo < 900:
        return BUS
    if tipo == 4 or 1000 <= tipo < 1100 or tipo == 1200:
        return BATTELLO
    if tipo == 7 or 1400 <= tipo < 1500:
        return FUNICOLARE
    if tipo == 6 or 1300 <= tipo < 1400:
        return ASCENSORE
    if tipo == 12:
        return NAVETTA
    return None  # i treni (2 e 100-199) sono già nell'orario di Pianifica


def righe(archivio, nome):
    if nome not in archivio.namelist():
        return
    with archivio.open(nome) as f:
        yield from csv.reader(io.TextIOWrapper(f, encoding="utf-8-sig", errors="replace", newline=""))


def tabella(archivio, nome, colonne):
    """Le colonne richieste di una tabella, come tuple: molto più veloce di DictReader sui milioni di righe."""
    lettore = righe(archivio, nome)
    testa = next(lettore, None)
    if testa is None:
        return
    posti = [testa.index(c) if c in testa else -1 for c in [x.strip() for x in colonne]]
    for r in lettore:
        if r:
            yield tuple(r[p].strip() if 0 <= p < len(r) else "" for p in posti)


def secondi(ora):
    p = ora.split(":")
    if len(p) < 2:
        return None
    try:
        return int(p[0]) * 3600 + int(p[1]) * 60 + (int(p[2]) if len(p) > 2 else 0)
    except ValueError:
        return None


def intero(testo, altrimenti=-1):
    try:
        return int(float(testo))
    except ValueError:
        return altrimenti


# --- Nomi ----------------------------------------------------------------------------------------------------------

PICCOLE = {"di", "del", "della", "dello", "dei", "degli", "delle", "da", "dal", "dalla", "a", "al", "alla", "ai", "alle", "in", "e", "ed", "con", "su", "per", "la", "il", "lo", "le", "i", "gli", "san"}
PICCOLE.discard("san")
SIGLE = {"FS", "FL1", "FL2", "FL3", "FL4", "FL5", "FL6", "FL7", "FL8", "QT8", "RAI", "INPS", "INAIL", "ASL", "USL", "ACI", "CNR", "CTO", "EUR", "GRA", "IKEA", "ENI", "ENEA", "IBM", "ITIS", "II", "III", "IV", "VI", "VII", "VIII", "IX", "XI", "XII", "XIII", "XIV", "XV", "XVI", "XVII", "XVIII", "XIX", "XX", "XXI", "XXII", "XXIII", "XXIV", "XXV", "M1", "M2", "M3", "M4", "M5"}
CODICE = re.compile(r"^(?:fermata\s+)?\d+\s*-\s*(?=\S)", re.IGNORECASE)
CODA = re.compile(r"\s*(?:/IMP\s*SPEC|_Asc\d*|\((?:(?:MA|MB1?|MC|FS|RL|RV|FL\d)[-/ ]?)+\)|\((?:capolinea|lav\.|lavori|provv)[^)]*\)|\(\d{4,}\))\s*$", re.IGNORECASE)
# «Facolta`», «Mondovi'» → «Facoltà», «Mondovì»; «Po'», «Ca' Foscari» e «Pra'» sono giusti così.
ACCENTO = re.compile(r"\b([^\W\d_]*)([aeiouAEIOU])['`´](?=\W|$)")
TRONCHE = {"po", "ca", "de", "pra", "vo", "fra", "mo", "to", "di", "da", "ne", "a", "be", "co", "su", "va", "sta", "que", "pe"}
GRAVI = dict(zip("aeiouAEIOU", "àèìòùÀÈÌÒÙ"))
MINUSCOLE = re.compile(r"(?<=[^\W\d_] )(Di|Del|Della|Dello|Dei|Degli|Delle|Da|Dal|Dalla|Al|Alla|Ai|Alle|Ed|Con)(?= )")
PAROLA = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)?|\d+[^\W_]*", re.UNICODE)


def bello(nome):
    """«P.LE PRENESTINO» → «P.le Prenestino», «v.le lunigiana» → «V.le Lunigiana». I nomi già scritti bene restano."""
    if "Ã" in nome or "â€" in nome:
        # Scritto in UTF-8 e letto in Latin-1: «SolidarietÃ».
        try:
            nome = nome.encode("latin-1").decode("utf-8")
        except UnicodeError:
            pass
    nome = CODICE.sub("", CODA.sub("", " ".join(nome.split())))
    if not any(c.isalpha() for c in nome):
        return ""
    nome = ACCENTO.sub(lambda m: m.group(0) if (m.group(1) + m.group(2)).lower() in TRONCHE else m.group(1) + GRAVI[m.group(2)], nome)
    nome = maiuscole(nome)
    # Gli ultimi ritocchi, anche ai nomi scritti metà e metà: «Tiburtina F.s.», «S.agnese», «Parco Di Centocelle», «Eur».
    nome = re.sub(r"\bF\.\s?[sS]\.?(?=\W|$)", "FS", nome)
    nome = re.sub(r"\bS\.m\.", "S.M.", nome)
    nome = re.sub(r"\bS\.([^\W\d_])(?=[^\W\d_]{2})", lambda m: "S. " + m.group(1).upper(), nome)
    nome = re.sub(r"\bEur\b", "EUR", nome)
    nome = re.sub(r"\b[Pp]\. ?([Zz]{1,2}[Aa])\b", lambda m: "P." + m.group(1).lower(), nome)
    # «Staz.Ne», «C.Ne», «Q.Re», «F.Lli»: dopo il punto l'abbreviazione resta minuscola.
    nome = re.sub(r"(?<=[^\W\d_]\.)(Ne|Re|Lli|Le|Za|Zza|So|Go|Lo|Ta|To|Ia|Te|No|Ni|Tto|Tta)(?![^\W_]|\.)", lambda m: m.group(1).lower(), nome)
    # «Umberto i», «Z.i.», «Centro a2», «a.N.M.».
    nome = re.sub(r"(?<=[^\W\d_]{3}) (i{1,3}|iv|vi{0,3}|ix)(?=$| -|\)|,|/)", lambda m: " " + m.group(1).upper(), nome)
    nome = re.sub(r"\bZ\.\s?i\.", "Z.I.", nome)
    nome = re.sub(r"\ba(?=\.[A-Z]\.|\d\b)", "A", nome)
    nome = re.sub(r"(?<= )D'([^\W\d_])", lambda m: "d'" + m.group(1).upper(), nome)
    return MINUSCOLE.sub(lambda m: m.group(1).lower(), nome)[:80]


def gridate(nome):
    """«MONZA Cairoli», «BRESCIA Autostazione»: in un nome scritto bene le parole tutte maiuscole sono città, non sigle."""
    return re.sub(r"(?<![\w.'’])[A-ZÀ-Ù]{5,}(?![\w.])", lambda m: m.group(0) if m.group(0) in SIGLE else m.group(0).capitalize(), nome)


def maiuscole(nome):
    lettere = [c for c in nome if c.isalpha()]
    if not lettere or not (all(c.isupper() for c in lettere) or all(c.islower() for c in lettere)):
        # «QT8» o «Stazione di Mestre»: è già a posto (se una parola sola è tutta maiuscola è una sigla).
        return nome
    if len(lettere) <= 3 and nome.isupper() and " " not in nome:
        return nome

    prima = True

    def parola(m):
        nonlocal prima
        p = m.group(0)
        su = p.upper()
        inizio, prima = prima, False
        if su in SIGLE or p[0].isdigit():
            return su
        giu = p.lower()
        if not inizio and giu in PICCOLE:
            return giu
        # «dell'arte», «d'annunzio»: la seconda parte è maiuscola, la prima solo se comincia il nome.
        if "'" in giu or "’" in giu:
            segno = "'" if "'" in giu else "’"
            a, b = giu.split(segno, 1)
            if len(a) <= 5 and b:
                return (a.capitalize() if inizio else a) + segno + b.capitalize()
            return giu.capitalize()
        # «v.le», «p.za», «c.so»: dopo il punto resta minuscolo.
        if m.start() > 0 and nome[m.start() - 1] == "." and m.start() > 1 and nome[m.start() - 2].isalpha() and (m.start() < 3 or not nome[m.start() - 3].isalpha()) and giu in {"le", "za", "zza", "so", "go", "lo", "co", "ta", "ia", "te", "no"}:
            return giu
        return giu.capitalize()

    return PAROLA.sub(parola, nome)


def normale(nome):
    s = unicodedata.normalize("NFKD", nome).encode("ascii", "ignore").decode("ascii").casefold()
    return " ".join(re.findall(r"[a-z0-9]+", s))


def metri(a, b):
    dy = (a[0] - b[0]) * 111195.0
    dx = (a[1] - b[1]) * 111195.0 * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot(dx, dy)


# --- Una fonte GTFS ------------------------------------------------------------------------------------------------

class Fonte:
    """Le corse urbane di un archivio nei prossimi giorni: linee, fermate e passaggi in memoria."""

    def __init__(self, percorso, conf, primo):
        z = zipfile.ZipFile(percorso)
        if sum(i.file_size for i in z.infolist()) > MASSIMO_ESTRATTO:
            raise ValueError("archivio troppo grande da estratto")
        # Alcuni archivi hanno le tabelle in una sottocartella: valgono solo quelle in cima.
        if "stop_times.txt" not in z.namelist():
            raise ValueError("manca stop_times.txt")
        self.conf = conf
        aziende = {a: n for a, n in tabella(z, "agency.txt", ("agency_id", "agency_name"))}
        senza = [normale(x) for x in conf.get("senza", [])]
        self.linee = {}
        tipi = {int(k): v for k, v in conf.get("tipi", {}).items()}
        visti = defaultdict(int)
        for rid, ag, corto, lungo, tipo, colore in tabella(z, "routes.txt", ("route_id", "agency_id", "route_short_name", "route_long_name", "route_type", "route_color")):
            if corto in ("None", "null"):  # numero perso da chi ha convertito i dati: basta il mezzo, la direzione la dice già
                corto = lungo = ""
            visti[f"{tipo} {corto}"[:20]] += 1
            m = tipi.get(intero(tipo), modo(intero(tipo)))
            for cerca, metti in conf.get("nomi", []):
                corto = re.sub(cerca, metti, corto)
            if m is None or (conf.get("ferro") and m not in FERRO):
                continue
            nome_az = normale(aziende.get(ag, next(iter(aziende.values()), "") if len(aziende) == 1 else ""))
            if any(re.search(r"\b" + re.escape(s) + r"\b", nome_az) for s in senza):
                continue
            self.linee[rid] = (m, corto, lungo, colore if re.fullmatch(r"[0-9A-Fa-f]{6}", colore) else "", aziende.get(ag, ""))
        if not self.linee:
            raise ValueError("nessuna linea urbana: " + ", ".join(sorted(visti, key=lambda x: x.startswith("3 "))[:12]))
        servizi = self.prolunga(z, self.giorni(z, primo), primo)
        self.corse = {}
        for tid, rid, sid, verso in tabella(z, "trips.txt", ("trip_id", "route_id", "service_id", "trip_headsign")):
            if rid in self.linee and servizi.get((self.gruppo(rid), sid)):
                self.corse[tid] = (rid, servizi[(self.gruppo(rid), sid)], verso)
        if not self.corse:
            raise ValueError("nessuna corsa nei prossimi giorni")
        self.fermate = {}
        for s, nome, lat, lon in tabella(z, "stops.txt", ("stop_id", "stop_name", "stop_lat", "stop_lon")):
            try:
                la, lo = float(lat), float(lon)
            except ValueError:
                continue
            if 35 <= la <= 48 and 6 <= lo <= 19:
                for cerca, metti in conf.get("fermate", []):
                    nome = re.sub(cerca, metti, nome.strip())
                self.fermate[s] = (gridate(bello(nome)) or "Fermata", la, lo)
        passaggi = defaultdict(list)
        for tid, arr, par, s, n in tabella(z, "stop_times.txt", ("trip_id", "arrival_time", "departure_time", "stop_id", "stop_sequence")):
            if tid in self.corse:
                passaggi[tid].append((intero(n, 0), s, secondi(par) if par else None, secondi(arr) if arr else None))
        self.passaggi = {}
        for tid, l in passaggi.items():
            l.sort(key=lambda x: x[0])
            tempi = [p if p is not None else a for _, _, p, a in l]
            if tempi[0] is None or tempi[-1] is None:
                continue
            # Le fermate senza ora (GTFS le lascia vuote fra due note) vanno in proporzione.
            i = 0
            while i < len(tempi):
                if tempi[i] is None:
                    j = i
                    while tempi[j] is None:
                        j += 1
                    a, b = tempi[i - 1], tempi[j]
                    for k in range(i, j):
                        tempi[k] = a + (b - a) * (k - i + 1) // (j - i + 1)
                    i = j
                i += 1
            if any(b < a for a, b in zip(tempi, tempi[1:])) or tempi[0] < 0 or tempi[-1] > 48 * 3600:
                continue
            buoni = [(x[1], t) for x, t in zip(l, tempi) if x[1] in self.fermate]
            if len(buoni) >= 2:
                self.passaggi[tid] = buoni
        # Le corse «a frequenza» (metropolitane): una partenza ogni tanti secondi.
        self.frequenze = defaultdict(list)
        for tid, da, a, ogni in tabella(z, "frequencies.txt", ("trip_id", "start_time", "end_time", "headway_secs")):
            d, f, o = secondi(da), secondi(a), intero(ogni, 0)
            if tid in self.passaggi and d is not None and f is not None and o >= 30:
                self.frequenze[tid] += range(d, min(f, d + 48 * 3600), o)
        if not self.passaggi:
            raise ValueError("corse senza fermate")

    def prolunga(self, z, servizi, primo):
        """Molte città pubblicano l'orario per poche settimane, e a volte solo quello di alcune linee (a Roma le metro). Nei
        giorni senza orario vale quello dell'ultimo giorno uguale: stesso giorno della settimana, o almeno feriale, sabato o
        festivo ([modelli_dei_giorni]). Il conto è per linea (i bus tutti insieme); [ultimi] è l'ultimo giorno pubblicato, da
        [primo]: dopo, l'app dice «orari indicativi». Restituisce i giorni di ogni (gruppo, servizio)."""
        corse = defaultdict(lambda: [0] * (PASSATO + GIORNI))
        usati = set()
        for rid, sid in tabella(z, "trips.txt", ("route_id", "service_id")):
            if rid in self.linee and servizi.get(sid):
                usati.add((self.gruppo(rid), sid))
                g = servizi[sid]
                while g:
                    corse[self.gruppo(rid)][(g & -g).bit_length() - 1] += 1
                    g &= g - 1
        tutti = [primo + datetime.timedelta(days=n - PASSATO) for n in range(PASSATO + GIORNI)]
        self.ultimi, modelli, self.strani = {}, {}, []
        for gr, c in corse.items():
            # Una metro non sparisce il martedì: è un buco. Un battello o una funicolare senza corse invece è fermo.
            a, copie, strani = modelli_dei_giorni(c, tutti, gr == "bus" or self.linee[gr][0] in (METRO, TRAM))
            strani = [n for n in strani if n >= PASSATO]
            # Da un giorno rifatto in poi gli orari si dicono indicativi.
            self.ultimi[gr] = max(min([a] + [n - 1 for n in strani]) - PASSATO, 0)
            modelli[gr] = {n: k for n, k in copie.items() if n >= PASSATO}
            if strani:
                nome = "bus" if gr == "bus" else self.linee[gr][1] or self.linee[gr][2]
                self.strani.append(f"{nome}: {len(strani)} giorni con poche corse, rifatti su giorni uguali ({', '.join(tutti[n].strftime('%d/%m') for n in strani[:6])})")
        fatti = {}
        for gr, sid in usati:
            g = servizi[sid]
            for n, k in modelli[gr].items():
                g = g & ~(1 << n) | (g >> k & 1) << n
            fatti[(gr, sid)] = g >> PASSATO
        return fatti

    def gruppo(self, rid):
        return "bus" if self.linee[rid][0] == BUS else rid

    @staticmethod
    def giorni(z, primo):
        """Per ogni servizio i giorni in cui viaggia, un bit per giorno da [PASSATO] giorni prima di [primo]."""
        bit = defaultdict(int)
        ultimo = primo + datetime.timedelta(days=GIORNI - 1)
        primo = primo - datetime.timedelta(days=PASSATO)

        def giorno(t):
            return datetime.date(int(t[0:4]), int(t[4:6]), int(t[6:8]))

        for r in tabella(z, "calendar.txt", ("service_id", "start_date", "end_date", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")):
            try:
                da, a = max(giorno(r[1]), primo), min(giorno(r[2]), ultimo)
            except (ValueError, IndexError):
                continue
            g = da
            while g <= a:
                if r[3 + g.weekday()] == "1":
                    bit[r[0]] |= 1 << (g - primo).days
                g += datetime.timedelta(days=1)
        for s, d, tipo in tabella(z, "calendar_dates.txt", ("service_id", "date", "exception_type")):
            try:
                n = (giorno(d) - primo).days
            except (ValueError, IndexError):
                continue
            if 0 <= n < PASSATO + GIORNI:
                if tipo == "1":
                    bit[s] |= 1 << n
                else:
                    bit[s] &= ~(1 << n)
        return bit


# --- La rete di una città ------------------------------------------------------------------------------------------

class Rete:
    def __init__(self):
        self.aziende = {}      # (nome, attribuzione) → posto
        self.ultimi = {}       # linea → ultimo giorno pubblicato (da primo)
        self.linee = {}        # (modo, nome, intero, azienda) → posto
        self.colori = {}
        self.fermate = []      # (nome, lat, lon)
        self.vicine = defaultdict(list)
        self.legate = {}
        self.percorsi = defaultdict(lambda: defaultdict(lambda: defaultdict(int)))  # (linea, verso, fermate) → tempi → partenza → giorni
        self.corse = 0
        self.vivi = []         # per ogni fonte con la diretta: (la configurazione, linee del flusso → linea, fonte)
        self.posto = {}        # fermata → posto nel pacchetto, da byte()

    def fermata(self, fonte, s):
        """Le due paline di una fermata (stesso nome, entro 90 metri) sono un punto solo."""
        chiave = (id(fonte), s)
        if chiave in self.legate:
            return self.legate[chiave]
        nome, la, lo = fonte.fermate[s]
        n = normale(nome)
        for i in self.vicine[n]:
            if metri(self.fermate[i][1:], (la, lo)) <= STESSO_NOME_METRI:
                self.legate[chiave] = i
                return i
        self.fermate.append((nome, la, lo))
        self.vicine[n].append(len(self.fermate) - 1)
        self.legate[chiave] = len(self.fermate) - 1
        return len(self.fermate) - 1

    def aggiungi(self, fonte, conf, citta):
        riquadro = citta.get("riquadro")
        nomi = {**citta.get("linee", {}), **conf.get("linee", {})}
        az = self.aziende.setdefault((conf.get("azienda", ""), conf["attribuzione"]), len(self.aziende))
        dentro = {s: riquadro is None or (riquadro[0] <= la <= riquadro[1] and riquadro[2] <= lo <= riquadro[3]) for s, (_, la, lo) in fonte.fermate.items()}
        vive = {}
        if conf.get("diretta"):
            self.vivi.append((conf["diretta"], vive, fonte))
        for tid, passaggi in fonte.passaggi.items():
            rid, giorni, verso = fonte.corse[tid]
            m, corto, lungo, colore, azienda = fonte.linee[rid]
            utili = [(s, t) for s, t in passaggi if dentro[s]]
            if len(utili) < 2:
                continue
            fila, tempi = [], []
            for s, t in utili:
                f = self.fermata(fonte, s)
                if fila and fila[-1] == f:
                    continue
                fila.append(f)
                tempi.append(t)
            if len(fila) < 2:
                continue
            m, nome, intero_ = self.nome(m, corto, lungo, nomi)
            linea = vive[rid] = self.linee.setdefault((m, nome, intero_, az), len(self.linee))
            self.ultimi[linea] = max(self.ultimi.get(linea, 0), fonte.ultimi[fonte.gruppo(rid)])
            # I colori della città, se quelli dell'archivio non sono quelli dei cartelli.
            colore = citta.get("colori", {}).get(nome, colore)
            if colore and colore.upper() not in ("FFFFFF", "000000"):
                self.colori.setdefault(linea, int(colore, 16) + 1)
            diff = tuple((b - a) // 60 for a, b in zip([tempi[0]] * len(tempi), tempi))
            diff = tuple(b - a for a, b in zip(diff, diff[1:]))
            direzione = bello(re.sub(r"^(?:limitat[oa]|prolungat[oa]|deviat[oa])\s*[,:-]\s*", "", verso, flags=re.IGNORECASE)) or fonte.fermate[passaggi[-1][0]][0]
            prof = self.percorsi[(linea, direzione, tuple(fila))][diff]
            partenze = [tempi[0]]
            if tid in fonte.frequenze:
                scarto = tempi[0] - passaggi[0][1]
                partenze = [p + scarto for p in fonte.frequenze[tid]]
            for p in partenze:
                prof[p // 60] |= giorni
                self.corse += 1

    @staticmethod
    def nome(m, corto, lungo, nomi):
        """Il modo, il nome della linea e, se «Metro B» non basta, quello intero («Marconi Express»). In citta.json: «B», «=nome
        intero» o «5=nome intero» se anche il modo è sbagliato."""
        for k in (f"{m}:{corto}", corto):
            if k in nomi:
                prima, uguale, v = nomi[k].partition("=")
                return (int(prima or m), "", v) if uguale else (m, prima, "")
        corto = re.sub(r"^linea\s+(?=\S)", "", " ".join(corto.split()), flags=re.IGNORECASE).rstrip(".")
        if m in (ASCENSORE, FUNICOLARE, NAVETTA) and lungo:
            return m, corto[:16], bello(lungo)[:60]
        if not corto:
            # Solo il percorso («Pescara Terminal bus - Colle Renazzo»): il nome è il numero, se comincia con quello; se no
            # basta il mezzo, che la direzione la dice già.
            numero = re.match(r"(?:linea\s+)?([A-Z]{0,2}\d{1,3}(?:/?[A-Z]{1,2})?/?)(?=\s|:|-|$)", " ".join(lungo.split()), re.IGNORECASE)
            corto = numero.group(1).upper() if numero else "" if len(lungo) > 12 else lungo.strip()
        elif re.search(r"[A-ZÀ-Ù]{5}|[A-ZÀ-Ù]{4}-[A-ZÀ-Ù]{4}", corto) or len(corto) > 8 and " " in corto:
            corto = re.sub(r" ([a-z])$", lambda x: " " + x.group(1).upper(), bello(corto))  # «BLU FERIALE», «CIRCOLARE A»
        return m, corto[:24].strip(), ""

    # --- Scrittura ---

    def byte(self, primo):
        testi, elenco = {}, []

        def testo(t):
            if t not in testi:
                testi[t] = len(elenco)
                elenco.append(t.encode("utf-8")[:255].decode("utf-8", "ignore").encode("utf-8"))
            return testi[t]

        servizi = {}
        corpo = bytearray()

        def v(n):
            if n < 0:
                raise ValueError("numero negativo")
            while n > 127:
                corpo.append(n & 127 | 128)
                n >>= 7
            corpo.append(n)

        def z(n):
            v(n * 2 if n >= 0 else -n * 2 - 1)

        testo("")
        v(len(self.aziende))
        for nome, attr in self.aziende:
            v(testo(nome))
            v(testo(attr))
        usate = sorted({f for _, _, fila in self.percorsi for f in fila}, key=lambda i: (round(self.fermate[i][1], 2), self.fermate[i][2]))
        posto = self.posto = {f: i for i, f in enumerate(usate)}
        v(len(self.linee))
        for i, (m, nome, intero_, az) in enumerate(self.linee):
            v(m)
            v(testo(nome))
            v(testo(intero_))
            v(az)
            v(self.colori.get(i, 0))
            v(self.ultimi[i])
        v(len(usate))
        la0 = lo0 = 0
        for f in usate:
            nome, la, lo = self.fermate[f]
            a, b = round(la * 1e5), round(lo * 1e5)
            v(testo(nome))
            z(a - la0)
            z(b - lo0)
            la0, lo0 = a, b
        v(len(self.percorsi))
        passaggi = profili = 0
        for (linea, verso, fila), prof in sorted(self.percorsi.items()):
            v(linea)
            v(testo(verso))
            v(len(fila))
            prima = 0
            for f in fila:
                z(posto[f] - prima)
                prima = posto[f]
            v(len(prof))
            for diff, partenze in sorted(prof.items()):
                profili += 1
                for d in diff:
                    v(d)
                gruppi = defaultdict(list)
                for p, g in partenze.items():
                    gruppi[servizi.setdefault(g, len(servizi))].append(p)
                v(len(gruppi))
                for s, l in sorted(gruppi.items()):
                    v(s)
                    v(len(l))
                    prima_p = 0
                    for p in sorted(l):
                        v(p - prima_p)
                        prima_p = p
                    passaggi += len(l) * len(fila)
        # Testi e servizi stanno in testa, ma si conoscono solo adesso.
        resto, corpo = corpo, bytearray()
        v((primo - EPOCA).days)
        v(GIORNI)
        v(len(elenco))
        for t in elenco:
            v(len(t))
            corpo.extend(t)
        v(len(servizi))
        for g in servizi:
            corpo.extend(g.to_bytes((GIORNI + 7) // 8, "little"))
        tutto = bytes(corpo) + bytes(resto)
        c = zlib.compressobj(9, zlib.DEFLATED, -15, 9)
        compresso = c.compress(tutto) + c.flush()
        tipi = defaultdict(int)
        for m, *_ in self.linee:
            tipi[m] += 1
        return FORMATO.encode() + struct.pack("<I", len(tutto)) + compresso, {
            "fermate": len(usate), "linee": len(self.linee), "percorsi": len(self.percorsi), "profili": profili, "passaggi": passaggi,
            "estratto": len(tutto), "ferro": sum(n for m, n in tipi.items() if m in FERRO), "bus": tipi[BUS],
            "riquadro": [round(f(self.fermate[i][k] for i in usate), 4) for f, k in ((min, 1), (max, 1), (min, 2), (max, 2))] if usate else None,
        }

    def vivo(self):
        """I nomi di linee e fermate nei flussi in tempo reale, dopo byte(); None se la città non ne ha."""
        corpo = bytearray()

        def v(n):
            while n > 127:
                corpo.append(n & 127 | 128)
                n >>= 7
            corpo.append(n)

        def testo(t):
            b = t.encode("utf-8")
            v(len(b))
            corpo.extend(b)

        flussi = []
        for diretta, linee, fonte in self.vivi:
            fermate = sorted((self.posto[f], s) for (x, s), f in self.legate.items() if x == id(fonte) and f in self.posto)
            if linee and fermate:
                flussi.append((diretta, linee, fermate))
        if not flussi:
            return None
        v(len(flussi))
        for diretta, linee, fermate in flussi:
            testo(diretta["corse"])
            testo(diretta.get("posizioni", ""))
            testo(diretta["fonte"])
            v(len(linee))
            for rid, linea in sorted(linee.items()):
                testo(rid)
                v(linea)
            v(len(fermate))
            prima = 0
            for p, s in fermate:
                testo(s)
                v(p - prima)
                prima = p
        c = zlib.compressobj(9, zlib.DEFLATED, -15, 9)
        return b"MTV1" + struct.pack("<I", len(corpo)) + c.compress(bytes(corpo)) + c.flush()

    def ultimo_giorno(self, primo):
        """Il giorno in cui finisce l'orario pubblicato, per metà delle linee."""
        tutti = sorted(self.ultimi.values())
        return primo + datetime.timedelta(days=tutti[len(tutti) // 2] if tutti else 0)


def celle(dati):
    """Dove sono le fermate di un pacchetto, a quadretti di CELLA gradi: per ogni riga [righe dalla precedente, quante caselle, (colonne dalla
    precedente, fermate) …]. L'app sceglie da qui quale città scaricare, senza aprirle tutte."""
    d, i = zlib.decompress(dati[8:], -15), 0

    def v():
        nonlocal i
        n = s = 0
        while True:
            c = d[i]
            i += 1
            n |= (c & 127) << s
            s += 7
            if c < 128:
                return n

    def zig():
        n = v()
        return n >> 1 if n % 2 == 0 else -(n + 1 >> 1)

    v()
    giorni = v()
    for _ in range(v()):  # le stringhe
        lungo = v()
        i += lungo
    servizi = v()
    i += servizi * ((giorni + 7) // 8)
    for _ in range(2 * v()):  # le aziende
        v()
    for _ in range(6 * v()):  # le linee
        v()
    righe, lat, lon = {}, 0, 0
    for _ in range(v()):
        v()
        lat += zig()
        lon += zig()
        riga = righe.setdefault(math.floor(lat / 1e5 / CELLA), {})
        colonna = math.floor(lon / 1e5 / CELLA)
        riga[colonna] = riga.get(colonna, 0) + 1
    fuori, prima = [], 0
    for r in sorted(righe):
        fuori += [r - prima, len(righe[r])]
        prima, col = r, 0
        for c in sorted(righe[r]):
            fuori += [c - col, righe[r][c]]
            col = c
    return fuori


# --- Scaricamento --------------------------------------------------------------------------------------------------

def indirizzi(conf):
    versione = conf.get("versione", "")
    if conf.get("pagina"):
        try:
            tmp = os.path.join(os.environ.get("RUNNER_TEMP", "/tmp"), "pagina.html")
            orari.scarica(conf["pagina"], tmp)
            trovate = re.findall(conf["modello"], open(tmp, encoding="utf-8", errors="replace").read())
            versione = max(trovate + [versione])
        except Exception as e:  # noqa: BLE001 - senza la pagina vale l'ultima versione nota
            print("pagina:", orari.pulito(e))
    return [u.replace("{versione}", versione) for u in conf["url"]]


def nap():
    """I numeri dei file del National Access Point: quelli noti (nap.json) e, se il sito risponde, quelli di oggi."""
    if not NAP:
        NAP.update(catalogo_nap.noti())
        try:
            NAP.update(catalogo_nap.leggi_catalogo())
        except Exception as e:  # noqa: BLE001 - valgono quelli noti
            print("catalogo nazionale non letto:", type(e).__name__, orari.pulito(e))
    return NAP


NAP = {}


def procura_o_errore(lavoro):
    try:
        return procura(*lavoro), None
    except Exception as e:  # noqa: BLE001 - si dice nel rapporto, accanto alla sua città
        return None, f"{type(e).__name__} {e}"


def procura_tutte(citta, archivi, locale):
    """Ogni fonte scaricata (e convertita, se è NeTEx) una volta sola, tre alla volta: molti siti sono lenti."""
    lavori = {}
    for c in citta:
        for i, f in enumerate(c["fonti"]):
            if "url" in f or "nap" in f:
                lavori[f.get("id") or f"{c['id']}-{i}"] = f
    if any("nap" in f for f in lavori.values()) and not locale:
        nap()  # prima dei processi, così il catalogo si legge una volta
    with ProcessPoolExecutor(3) as gruppo:
        return dict(zip(lavori, gruppo.map(procura_o_errore, [(k, f, archivi, locale) for k, f in lavori.items()])))


def procura(chiave, conf, archivi, locale):
    percorso = os.path.join(archivi, chiave + ".zip")
    if locale:
        if not os.path.exists(percorso):
            raise RuntimeError("archivio locale assente")
        return percorso, "locale"
    errori = []
    if conf.get("nap"):
        try:
            u = catalogo_nap.scarica_netex(nap()[conf["nap"]]["file"], conf["azienda"], percorso + ".grezzo", percorso + ".nuovo", conf.get("campi"))
            os.replace(percorso + ".nuovo", percorso)
            return percorso, u
        except Exception as e:  # noqa: BLE001 - se c'è, si prova anche l'archivio GTFS
            errori.append(f"NAP {conf['nap']}: {type(e).__name__} {orari.pulito(e, 200)}")
    for u in indirizzi(conf) if conf.get("url") else []:
        try:
            orari.scarica(u, percorso + ".nuovo")
            with zipfile.ZipFile(percorso + ".nuovo") as z:
                if "stop_times.txt" not in z.namelist():
                    raise ValueError("non è un GTFS: " + ", ".join(z.namelist()[:4]))
            os.replace(percorso + ".nuovo", percorso)
            return percorso, u
        except Exception as e:  # noqa: BLE001 - si prova la copia successiva
            errori.append(f"{u.split('/')[2]}: {type(e).__name__} {orari.pulito(e, 90)}")
    raise RuntimeError("; ".join(errori))


def main():
    arg = [a for a in sys.argv[1:] if not a.startswith("--")]
    locale = "--locale" in sys.argv
    precedenti = None
    if "--precedenti" in sys.argv:
        precedenti = sys.argv[sys.argv.index("--precedenti") + 1]
        arg.remove(precedenti)
    if len(arg) != 2:
        raise SystemExit(__doc__)
    archivi, uscita = arg
    os.makedirs(archivi, exist_ok=True)
    os.makedirs(uscita, exist_ok=True)
    catalogo = json.load(open(os.path.join(QUI, "citta.json"), encoding="utf-8"))
    citta = catalogo["citta"]
    definite = {f["id"]: f for c in citta for f in c["fonti"] if "id" in f and ("url" in f or "nap" in f)}
    volte = defaultdict(int)
    for c in citta:
        for i, f in enumerate(c["fonti"]):
            volte[f.get("id") or f"{c['id']}-{i}"] += 1
    oggi = datetime.date.today()
    primo = oggi - datetime.timedelta(days=1)
    vecchi = {}
    if precedenti:
        try:
            prima = json.load(open(os.path.join(precedenti, "indice.json"), encoding="utf-8"))
            vecchi = {v["id"]: v for v in prima["citta"] if prima["formato"] == FORMATO}
        except (OSError, ValueError, KeyError):
            pass
    indice, tabella_md, avvisi, aperte = [], [], [], {}
    pronte = procura_tutte(citta, archivi, locale)
    print(f"fonti scaricate: {sum(1 for x, _ in pronte.values() if x)} su {len(pronte)}", flush=True)
    for c in citta:
        inizio = time.time()
        rete, note, da, prese = Rete(), [], [], []
        for i, f in enumerate(c["fonti"]):
            chiave = f.get("id") or f"{c['id']}-{i}"
            conf = definite.get(chiave, f)
            try:
                if chiave not in aperte:
                    presa, errore = pronte[chiave]
                    if presa is None:
                        raise RuntimeError(errore)
                    percorso, url = presa
                    aperte[chiave] = Fonte(percorso, conf, primo)
                    da.append(url.split("/")[2] if "/" in url else url)
                    note += [f"{chiave}: {x}" for x in aperte[chiave].strani[:6]]
                rete.aggiungi(aperte[chiave], conf, c)
                prese.append(chiave)
            except Exception as e:  # noqa: BLE001 - ogni fonte è a sé
                note.append(f"{chiave}: {type(e).__name__} {orari.pulito(e)}")
                aperte.pop(chiave, None)
            volte[chiave] -= 1
            if volte[chiave] == 0:
                aperte.pop(chiave, None)
        voce = {"id": c["id"], "nome": c["nome"]}
        file = os.path.join(uscita, c["id"] + ".bin")
        vecchio = vecchi.get(c["id"])
        # Il pacchetto di prima vale finché copre almeno dieci giorni: dopo l'ultimo giorno pubblicato i suoi orari sono indicativi.
        copre = vecchio and datetime.date.fromisoformat(vecchio["primo"]) + datetime.timedelta(days=GIORNI - 10) >= oggi
        # Se manca una fonte che c'era, vale di più lui.
        meno = copre and set(vecchio.get("fonti", [])) - set(prese)
        dati, misure = rete.byte(primo) if rete.percorsi and not meno else (b"", {})
        # Anche se la fonte c'è ma ha perso più di metà della rete: di solito è un archivio pubblicato a metà.
        if dati and copre and len(dati) < vecchio["byte"] * 0.5:
            note.append(f"il pacchetto nuovo è di {len(dati)} byte, prima {vecchio['byte']}: resta quello di prima")
            dati = b""
        if dati:
            open(file, "wb").write(dati)
            if c.get("parziale") or len(prese) < len(c["fonti"]):
                voce["parziale"] = True
            voce.update(fonti=prese, byte=len(dati), sha256=hashlib.sha256(dati).hexdigest(), primo=primo.isoformat(), ultimo=rete.ultimo_giorno(primo).isoformat(),
                        riquadro=misure.pop("riquadro"), aziende=sorted({a for a, _ in rete.aziende if a}), attribuzioni=[t for _, t in rete.aziende])
            vivo = rete.vivo()
            if vivo:
                open(os.path.join(uscita, c["id"] + ".vivo"), "wb").write(vivo)
                voce["vivo"] = {"byte": len(vivo), "sha256": hashlib.sha256(vivo).hexdigest()}
            esito = "nuovo"
        elif copre:
            open(file, "wb").write(open(os.path.join(precedenti, c["id"] + ".bin"), "rb").read())
            if vecchio.get("vivo"):
                open(os.path.join(uscita, c["id"] + ".vivo"), "wb").write(open(os.path.join(precedenti, c["id"] + ".vivo"), "rb").read())
            voce, misure, esito = vecchio, {}, "tenuto il precedente"
        else:
            tabella_md.append(f"| {c['nome']} | mancante | | | | | | |")
            avvisi += [f"{c['nome']}: {n}" for n in note]
            print(c["id"], "mancante", *note, flush=True)
            continue
        voce["celle"] = celle(open(file, "rb").read())
        voce["regione"], voce["province"] = c["regione"], c["province"]  # per gli scioperi dei mezzi di quella città
        indice.append(voce)
        avvisi += [f"{c['nome']}: {n}" for n in note]
        if voce["ultimo"] < (oggi + datetime.timedelta(days=8)).isoformat():
            avvisi.append(f"{c['nome']}: orario solo fino al {voce['ultimo']}")
        tabella_md.append(f"| {c['nome']} | {esito} | {round(voce['byte'] / 1024)} | {misure.get('fermate', '')} | {misure.get('ferro', '')} + {misure.get('bus', '')} | "
                          f"{misure.get('profili', '')} | {voce['ultimo']} | {', '.join(da)}{', in diretta' if voce.get('vivo') else ''} |")
        print(c["id"], esito, voce["byte"], json.dumps(misure), f"{time.time() - inizio:.0f}s", *note, flush=True)
    if not indice:
        raise SystemExit("nessuna città")
    peso = sum(v["byte"] for v in indice)
    print("in tutto", len(indice), "città,", peso, "byte")
    ci_sono = {v["id"] for v in indice}
    mancano = [x for x in catalogo["senzaOrario"] if len(x) < 5 or x[4] not in ci_sono]
    json.dump({"formato": FORMATO, "data": oggi.isoformat(), "fuori": [x[1:4] for x in mancano], "mancano": sorted(x[0] for x in mancano), "citta": indice},
              open(os.path.join(uscita, "indice.json"), "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
    md = [f"### Orari delle città, {oggi.isoformat()}", "", f"{len(indice)} città, {round(peso / 1024)} KB in tutto.", "",
          "| Città | Esito | KB | Fermate | Linee ferro + bus | Profili | Fino al | Da |", "|---|---|---|---|---|---|---|---|"] + tabella_md
    md += ["", "Senza orario: " + ", ".join(sorted(x[0] for x in mancano)) + "."]
    if avvisi:
        md += ["", "**Da guardare**", ""] + [f"- {a}" for a in avvisi]
    open(os.path.join(uscita, "rapporto.md"), "w", encoding="utf-8").write("\n".join(md) + "\n")


if __name__ == "__main__":
    main()
