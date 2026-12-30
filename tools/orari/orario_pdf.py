#!/usr/bin/env python3
"""L'orario regionale di Trenitalia in PDF («In Treno», trenitalia.com) diventa GTFS: serve per Trenitalia Tper, che l'orario
come dati aperti non lo pubblica.

    python3 -I tools/orari/orario_pdf.py <parole.json[.gz]> <uscita.zip> [id del pack, «tper» se manca]

Legge le parole con la loro posizione (parole_pdf.py), mai il PDF. Ogni pagina ha una o due tabelle: in alto i numeri dei treni con i
simboli e le note, a sinistra le stazioni, nelle caselle le ore. Regole:
  - si tengono solo i treni con la nota dell'impresa chiesta («nota» in pack.json), e i suoi bus sostitutivi (simbolo «0»);
  - le ore in corsivo sono coincidenze con altri treni: non contano;
  - i giorni sono nelle note («Si effettua nei lavorativi…», «Sospeso il 25/12…») o nella fascia che corre a sinistra delle ore: in
    cima e in fondo porta il segno dei lavorativi, dei festivi, … (FASCIA); senza segno rimanda a una nota. Una nota che non si
    capisce, o una fascia senza segno né nota, fa saltare il treno: mai indovinare un giorno;
  - lo stesso treno sta in più quadri e in più colonne con giorni diversi: per ogni giorno si mettono insieme le colonne che valgono
    quel giorno, e se due dicono ore diverse per la stessa stazione il treno quel giorno si salta;
  - ogni stazione è una del catalogo (stazioni_curato.json), per nome fra quelle della zona o a mano («nomi» in pack.json); un treno
    che per arrivarci dovrebbe correre troppo dice che è un'omonima: si salta.
Se troppo resta fuori il file non è più fatto come quello che si conosce: errore, e resta l'orario della volta prima.

La lettura è stata provata il 28 dicembre 2026 sui treni di Trenitalia, che stanno negli stessi quadri e hanno anche l'orario come
dati aperti (NAP, TRENITALIA-RER): stessi giorni e, dove le due edizioni sono la stessa, stesse ore.
"""
import collections
import csv
import datetime
import gzip
import io
import json
import os
import re
import sys
import zipfile

QUI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, QUI)

CIFRE = {c: str(i) for i, c in enumerate("!\"#$%&'()*")}  # le note oltre la 9 sono scritte con questi segni
ORA = re.compile(r"([01]\d|2[0-3])\.([0-5]\d)")
KMH = 170  # i regionali arrivano a 160
TRENO = re.compile(r"[A-Z]{0,2}\d{1,5}[A-Z]?")
# La fascia dei giorni (carattere LogoFS): la riga senza segno e i segni della legenda, a pagina III.
FASCIA = {"(cid:26)": "", "(cid:55)": "lavorativi escluso il sabato", "(cid:56)": "tutti i giorni escluso il sabato", "(cid:57)": "sabato e festivi",
          "(cid:58)": "lavorativi", "(cid:59)": "festivi"}
MESI = {m: i + 1 for i, m in enumerate("gennaio febbraio marzo aprile maggio giugno luglio agosto settembre ottobre novembre dicembre".split())}


def nota_n(t):
    """«7» → 7, «"$» → 13."""
    return int("".join(CIFRE.get(c, c) for c in t)) if all(c in CIFRE or c.isdigit() for c in t) else None


class Colonna:
    __slots__ = ("numero", "simbolo", "note", "segni", "x", "ore", "pagina", "quadro", "fascia")

    def __init__(self, numero, x, pagina, quadro):
        self.numero, self.x, self.pagina, self.quadro = numero, x, pagina, quadro
        self.simbolo, self.note, self.segni, self.ore = "", [], set(), []
        self.fascia = set()


class Pagina:
    def __init__(self, n, dati, caratteri):
        self.n = n
        self.parole = [(caratteri[f], k, x0, y, x1, t) for f, k, x0, y, x1, t in dati[2]]
        self.note, self.lettere, self.colonne, self.titolo, self.strani = {}, {}, [], "", []
        quadro = [p for p in self.parole if p[0] == "Arial-BoldMT" and p[1] > 12 and p[5].isdigit() and p[3] < 40]
        if not quadro:
            return
        self.quadro = int(quadro[0][5])
        # Le note stanno in una colonna a parte: a sinistra nelle pagine pari, a destra nelle dispari.
        self.sinistra = quadro[0][2] < 200
        self.margine = 131 if self.sinistra else quadro[0][2] - 3
        note = [p for p in self.parole if (p[2] < self.margine) == self.sinistra]
        tabella = [p for p in self.parole if (p[2] < self.margine) != self.sinistra]
        self._note(note)
        self._tabelle(tabella)

    def _note(self, parole):
        self.titolo = " ".join(p[5] for p in sorted((p for p in parole if p[0] == "Arial-BoldMT" and 8 < p[1] < 10), key=lambda p: (round(p[3]), p[2])))
        righe = collections.defaultdict(list)
        for p in parole:
            if p[1] < 8 and p[3] < 386:  # sotto c'è solo il numero di pagina
                righe[round(p[3] - (0 if p[0].startswith(("Infotra2", "FontTimeNotes", "infotra2")) else 0.5))].append(p)
        # Il numero della nota è mezzo punto più in alto del suo testo: righe vicine sono la stessa.
        ys, blocchi = sorted(righe), []
        for y in ys:
            if blocchi and y - blocchi[-1][0] <= 2:
                blocchi[-1][1].extend(righe[y])
            else:
                blocchi.append((y, list(righe[y])))
        dove = None
        for y, l in blocchi:
            l.sort(key=lambda p: p[2])
            if l[0][0] == "Infotra2" and nota_n(l[0][5]) is not None:
                dove = (self.note, nota_n(l[0][5]))
                l = l[1:]
            elif l[0][0] == "FontTimeNotes":
                dove = (self.lettere, l[0][5])
                l = l[1:]
            if dove:
                dove[0].setdefault(dove[1], []).extend(p[5] for p in l)
        for d in (self.note, self.lettere):
            for k, l in d.items():
                d[k] = re.sub(r"(?<=[a-zàèéìòù])- (?=[a-zàèéìòù])", "", " ".join(l).replace("-- ", "-").replace("- -", "-")).strip()

    def _tabelle(self, parole):
        # La riga dei numeri dei treni: sei punti sopra ci sono i simboli della classifica.
        testate = collections.defaultdict(list)
        for p in parole:
            if p[0] == "ArialMT" and p[1] < 6 and TRENO.fullmatch(p[5]) and any(s[0] == "infotra1" and 4 < p[3] - s[3] < 8 and abs((s[2] + s[4]) / 2 - (p[2] + p[4]) / 2) < 14 for s in parole):
                testate[round(p[3])].append(p)
        ys = []
        for y in sorted(testate):
            if ys and y - ys[-1] <= 1:
                testate[ys[-1]] += testate.pop(y)
            else:
                ys.append(y)
        for i, y in enumerate(ys):
            fine = ys[i + 1] - 8 if i + 1 < len(ys) else 1e9
            self._tabella([p for p in parole if y - 8 <= p[3] < fine], y, sorted(testate[y], key=lambda p: p[2]))

    def _tabella(self, parole, y0, numeri):
        colonne = [Colonna(p[5], (p[2] + p[4]) / 2, self.n, self.quadro) for p in numeri]
        prima = min(p[2] for p in numeri) - 6

        def vicina(p):
            c = min(colonne, key=lambda c: abs(c.x - (p[2] + p[4]) / 2))
            return c if abs(c.x - (p[2] + p[4]) / 2) < 18 else None

        # La testata finisce alla prima riga con delle ore o dei puntini.
        righe = collections.defaultdict(list)
        for p in parole:
            if p[3] > y0 + 8 and 5.2 < p[1] < 6 and p[0].startswith("Arial") and p[2] >= prima and (ORA.fullmatch(p[5]) or p[5] in ("·", "|")):
                righe[round(p[3])].append(p)
        gruppi = []
        for y in sorted(righe):
            if gruppi and y - gruppi[-1][0] <= 2:
                gruppi[-1][1].extend(righe[y])
            else:
                gruppi.append((y, list(righe[y])))
        if not gruppi:
            return
        inizio = gruppi[0][0] - 3
        for p in parole:
            if p[2] < prima - 6:
                continue
            if y0 - 8 < p[3] < y0 - 3 and p[0] == "infotra1" and (c := vicina(p)):
                c.simbolo += p[5]
            elif y0 + 3 < p[3] < inizio:
                if p[0] == "Infotra2" and p[5] not in (".", ",") and (c := vicina(p)):
                    n = nota_n(p[5])
                    if n is None:
                        self.strani.append(("nota", p[5]))
                    else:
                        c.note.append(n)
                elif p[0].lower() == "infotra1" and (c := vicina(p)):
                    c.segni.add(p[5])
        fasce = [p for p in parole if p[0] == "LogoFS" and 4 < p[1] < 5.5]
        etichette = [p for p in parole if p[2] < prima and p[0].startswith("Arial") and 5.2 < p[1] < 6]
        for y, celle in gruppi:
            nome = sorted((p for p in etichette if abs(p[3] - y) <= 1.6), key=lambda p: p[2])
            arrivo = bool(nome and nome[-1][5] == "a" and "Italic" in nome[-1][0])
            if arrivo:
                nome = nome[:-1]
            if nome and (nome[0][5].isdigit() or nome[0][5] in ("-", "–")):
                nome = nome[1:]
            # In fondo al nome possono esserci i numeri degli altri quadri di quella stazione.
            stazione = re.sub(r"(?:\s+\d{1,2},?)+$", "", " ".join(p[5] for p in nome))
            for p in celle:
                m = ORA.fullmatch(p[5])
                if not m or "Italic" in p[0]:
                    continue
                centro = (p[2] + p[4]) / 2
                possibili = [c for c in colonne if c.x <= centro + 1]
                if not possibili or centro - possibili[-1].x > 24 or not stazione:
                    self.strani.append(("ora", p[5], stazione, y))
                    continue
                vicini = {q[5] for q in parole if q[0].lower() == "infotra1" and -2 <= p[2] - q[4] + 2 <= 6 and abs(q[3] - p[3]) <= 1.6}
                lettere = {q[5] for q in parole if q[0] == "FontTimeNotes" and -1 <= p[3] - q[3] <= 3.5 and -3 <= p[2] - q[2] <= 9}
                possibili[-1].fascia |= {FASCIA.get(q[5], q[5]) for q in fasce if abs(q[3] - p[3]) <= 1.6 and -14 < (q[2] + q[4]) / 2 - possibili[-1].x < 4}
                possibili[-1].ore.append((stazione, arrivo, int(m.group(1)) * 60 + int(m.group(2)), frozenset(vicini), frozenset(lettere), y))
        self.colonne += colonne


def leggi_parole(percorso):
    apri = gzip.open if percorso.endswith(".gz") else open
    with apri(percorso, "rt", encoding="utf-8") as f:
        return json.load(f)


# --- I giorni -------------------------------------------------------------------------------------------------------------------

SETTIMANA = {n: i for i, n in enumerate("lunedì martedì mercoledì giovedì venerdì sabato domenica".split())}
DATA = r"(\d{1,2})/(\d{1,2})"
# Note che non riguardano i giorni: si leggono e non cambiano niente.
INNOCUE = re.compile(r"^(servizio di |a bordo |i viaggiatori |non sono ammessi|sono ammessi|l`orario del bus|gli autoservizi|da .+ istradato|per informazioni|contact center|treno |bus |fermata a|"
                     r"prenotazione|per i dettagli|il servizio|carrozz|posti|biciclett|servizi|in coincidenza|proveniente|prosegue)", re.IGNORECASE)


class NonCapita(ValueError):
    pass


class Calendario:
    """I giorni di validità dell'orario e che cosa dice una nota."""

    def __init__(self, primo, ultimo):
        from calendario import tipo_giorno
        self.primo, self.ultimo = primo, ultimo
        self.tutti = [primo + datetime.timedelta(days=n) for n in range((ultimo - primo).days + 1)]
        self.festivi = {d for d in self.tutti if tipo_giorno(d) == "festivo"}
        self.note = {}

    def data(self, giorno, mese):
        for anno in (self.primo.year, self.ultimo.year):
            try:
                d = datetime.date(anno, int(mese), int(giorno))
            except ValueError as e:
                raise NonCapita(f"{giorno}/{mese}") from e
            # L'orario comincia di domenica: qualche nota dice già il giorno prima.
            if self.primo - datetime.timedelta(days=2) <= d <= self.ultimo + datetime.timedelta(days=2):
                return d
        raise NonCapita(f"{giorno}/{mese} fuori dall'orario")

    def fra(self, da, a):
        return {d for d in self.tutti if da <= d <= a}

    def della_fascia(self, fascia):
        """I giorni del segno in cima alla fascia; None se non c'è un segno."""
        segni = fascia - {""}
        if not segni:
            return None
        if len(segni) > 1:
            raise NonCapita("fascia con più segni: " + ", ".join(sorted(segni)))
        s = segni.pop()
        feriali = {d for d in self.tutti if d not in self.festivi}
        if s == "lavorativi":
            return feriali
        if s == "festivi":
            return set(self.festivi)
        if s == "lavorativi escluso il sabato":
            return {d for d in feriali if d.weekday() != 5}
        if s == "sabato e festivi":
            return self.festivi | {d for d in self.tutti if d.weekday() == 5}
        if s == "tutti i giorni escluso il sabato":
            return {d for d in self.tutti if d.weekday() != 5}
        raise NonCapita("fascia con un segno sconosciuto: " + s)

    def giorni(self, testo):
        """(giorni in cui viaggia o None, giorni in cui è sospeso, [(stazione, giorni)] delle fermate solo certi giorni)."""
        if testo not in self.note:
            try:
                self.note[testo] = self._giorni(testo)
            except NonCapita as e:
                self.note[testo] = e
        x = self.note[testo]
        if isinstance(x, NonCapita):
            raise x
        return x

    def _giorni(self, testo):
        si, no, ferme = None, set(), []
        # «Rimini S. Giuliano dal 3/5.»: il punto chiude la frase solo se dopo ne comincia un'altra di quelle che conosciamo.
        for frase in re.split(r"\.\s+(?=(?:Si effettua|Sospes[oa]|Ferma |Non ferma|Servizio|Non sono|Sono|L`orario|Gli auto|Da |Per |Bus|Treno|Il servizio|CONTACT))|(?<=[a-z])\s+(?=(?:Si effettua|Sospes[oa]|Servizio di|Non sono ammessi|Sono ammessi|L`orario)\b)", testo.strip().rstrip(".")):
            frase = frase.strip().rstrip(".").strip()
            if not frase:
                continue
            if m := re.match(r"Si effettua\s+(.+)$", frase):
                si = (si or set()) | self.quali(m.group(1))
            elif m := re.match(r"Sospes[oa]\s+(.+)$", frase):
                no |= self.quali(m.group(1))
            elif m := re.match(r"(Non f|F)erma (?:a|ad|nelle stazioni di) (.+?) ((?:dal|dalla|il|la|nei|fino|solo)\b.+)$", frase):
                g = self.quali(m.group(3))
                ferme.append((m.group(2), set(self.tutti) - g if m.group(1) == "Non f" else g))
            elif not INNOCUE.match(frase):
                raise NonCapita(frase[:90])
        return si, no, ferme

    def quali(self, testo):
        """«il sabato e nei festivi dal 29/5 nonché il 1/5; la domenica»: i giorni."""
        fuori = set()
        for gruppo in testo.split(";"):
            prima = True
            for pezzo in re.split(r"\s*nonché\s*", gruppo.strip()):
                if pezzo.strip():
                    fuori |= self._pezzo(pezzo.strip(), prima)
                prima = False
        return fuori

    def _pezzo(self, testo, prima):
        resto, specie = testo, None

        def aggiungi(x):
            nonlocal specie
            specie = (specie or set()) | x
        while True:
            t = re.sub(r"^(e|,)\s+", "", resto)
            if m := re.match(r"nei (?:giorni )?lavorativi pre-?festivi\b", t):
                aggiungi({d for d in self.tutti if d not in self.festivi and self.festa(d + datetime.timedelta(days=1))})
            elif m := re.match(r"nei (?:giorni )?lavorativi,? escluso il sabato\b", t):
                aggiungi({d for d in self.tutti if d not in self.festivi and d.weekday() < 5})
            elif m := re.match(r"nei (?:giorni )?lavorativi\b", t):
                aggiungi({d for d in self.tutti if d not in self.festivi})
            elif m := re.match(r"nei (?:giorni )?festivi\b", t):
                aggiungi(set(self.festivi))
            elif m := re.match(r"(?:dal|dalla) (\w+) (?:al|alla) (\w+)\b", t):
                if m.group(1) not in SETTIMANA or m.group(2) not in SETTIMANA:
                    break
                a, b = SETTIMANA[m.group(1)], SETTIMANA[m.group(2)]
                aggiungi({d for d in self.tutti if (d.weekday() - a) % 7 <= (b - a) % 7})
            elif (m := re.match(r"(?:il|la|di|ogni) (\w+)\b", t)) and m.group(1) in SETTIMANA:
                aggiungi({d for d in self.tutti if d.weekday() == SETTIMANA[m.group(1)]})
            elif specie is not None and (m := re.match(r"(\w+)\b", t)) and m.group(1) in SETTIMANA:
                aggiungi({d for d in self.tutti if d.weekday() == SETTIMANA[m.group(1)]})
            else:
                break
            resto = t[m.end():].strip()
        if not resto:
            if specie is None:
                raise NonCapita(testo[:90])
            return specie
        periodi = set()
        while resto:
            t = re.sub(r"^(,\s*e|e|,)\s*", "", resto).strip()
            if m := re.match(rf"dal {DATA} al {DATA}", t):
                da, a = self.data(m.group(1), m.group(2)), self.data(m.group(3), m.group(4))
                if a < da:
                    raise NonCapita(testo[:90])
                periodi |= self.fra(da, a)
            elif m := re.match(rf"dal {DATA}", t):
                periodi |= self.fra(self.data(*m.groups()), self.ultimo)
            elif m := re.match(rf"fino al {DATA}", t):
                periodi |= self.fra(self.primo, self.data(*m.groups()))
            elif m := re.match(rf"(?:il |l'|i giorni )?{DATA}", t):
                periodi.add(self.data(*m.groups()))
            else:
                raise NonCapita(testo[:90])
            resto = t[m.end():].strip()
            if resto and not re.match(r"^(,|e\b)", resto):
                raise NonCapita(testo[:90])
        return periodi if specie is None else specie & periodi

    def festa(self, d):
        from calendario import tipo_giorno
        return tipo_giorno(d) == "festivo"


def validita(parole, caratteri):
    """Dalla copertina: «13 dicembre 2026 - 12 giugno 2027»."""
    for p in parole[:8]:
        t = " ".join(w[5] for w in p[2])
        if m := re.search(r"(\d{1,2}) (\w+) (20\d\d)\s*[-–]\s*(\d{1,2}) (\w+) (20\d\d)", t):
            a, b, c, d, e, f = m.groups()
            if b in MESI and e in MESI:
                return datetime.date(int(c), MESI[b], int(a)), datetime.date(int(f), MESI[e], int(d))
    raise ValueError("la copertina non dice da quando a quando vale")


# --- Le corse -------------------------------------------------------------------------------------------------------------------

class Stazioni:
    """Dal nome scritto nel quadro alla stazione del catalogo: per nome, fra quelle della zona."""

    def __init__(self, zona, nomi):
        import costruisci_orari as co
        self.normalizza, self.km, self.mie, self.trovate, self.veloci = co.normalizza, co.km, nomi, {}, set()
        self.cat = cat = co.Catalogo()
        self.per_nome = collections.defaultdict(dict)
        for s in cat.stazioni.values():
            la, lo = s.get("latitude"), s.get("longitude")
            if not isinstance(la, (int, float)) or not (zona[0] <= la <= zona[2] and zona[1] <= lo <= zona[3]) or not re.fullmatch(r"(S|NC\d)\d{5}", s["id"]):
                continue
            for i, n in enumerate((s["name"], *s.get("aliases", []))):
                self.per_nome[self.normalizza(n)].setdefault(s["id"], i)

    def stretto(self, nome):
        """Il nome per i confronti fra note e quadri: «S.Pietro» e «S. Pietro» sono uguali."""
        return self.normalizza(nome).replace(" ", "")

    def dove(self, codice):
        """Nome, latitudine e longitudine (None se il catalogo non le sa)."""
        i = self.cat.per_id[codice]
        return i.nome, i.lat, i.lon

    def troppo_veloce(self, fermate):
        """Il primo tratto che nessun regionale fa in quel tempo, o None: una delle due stazioni è un'omonima."""
        for (a, _, parte, _), (b, arriva, _, _) in zip(fermate, fermate[1:]):
            (da, *x), (verso, *y) = self.dove(a), self.dove(b)
            if x[0] is None or y[0] is None:
                continue
            distanza = self.km(*x, *y)
            # Le ore sono al minuto: un minuto di scarto ci sta.
            if distanza > 3 and distanza / (arriva - parte + 1) * 60 > KMH:
                return f"{da} – {verso}, {distanza:.0f} km in {arriva - parte} minuti"
        return None

    def senza_fine_doppia(self, fermate):
        """Un treno non arriva nello stesso minuto a Milano Porta Garibaldi e a Milano Centrale: sono due giorni diversi scritti insieme, e non si sa
        quale sia quale. Le due ultime fermate si tolgono, il resto è buono."""
        if len(fermate) < 4 or fermate[-1][1] != fermate[-2][1]:
            return fermate
        (_, *x), (_, *y) = self.dove(fermate[-2][0]), self.dove(fermate[-1][0])
        if x[0] is None or y[0] is None or self.km(*x, *y) <= 1:
            return fermate
        return fermate[:-2]

    def di(self, nome):
        if nome not in self.trovate:
            n = self.mie.get(nome)
            if n is None:
                c = self.per_nome.get(self.normalizza(nome), {})
                c = {k: i for k, i in c.items() if k.startswith("S")} or c  # i codici di ViaggiaTreno prima
                migliori = [k for k, i in c.items() if i == 0] or list(c)
                n = migliori[0] if len(migliori) == 1 else None
            self.trovate[nome] = n
        return self.trovate[nome]


class Rapporto:
    """Che cosa è rimasto fuori, e perché."""

    def __init__(self):
        self.colonne = 0
        self.saltate = collections.Counter()

    def salta(self, perche):
        self.saltate[perche] += 1

    def quota(self):
        return sum(self.saltate.values()) / max(1, self.colonne)


def corse(pagine, cal, stazioni, tiene, rapporto):
    """{(numero, è un bus): {((stazione, arriva, parte, vincolo), …): {giorni}}}: per ogni giorno le colonne che valgono, messe
    insieme. Il vincolo è quello dell'indice: 1 non si sale, 2 non si scende."""
    per_numero = collections.defaultdict(list)
    for p in pagine:
        for c in p.colonne:
            if not tiene(p, c):
                continue
            rapporto.colonne += 1
            try:
                giorni, fermate = della_colonna(p, c, cal, stazioni)
            except NonCapita as e:
                rapporto.salta(str(e))
                continue
            if giorni and fermate:
                per_numero[c.numero, c.simbolo == "0"].append((giorni, fermate))
    fuori = {}
    for chiave, colonne in per_numero.items():
        gruppi = collections.defaultdict(set)
        for d in cal.tutti:
            attive = tuple((i, tuple(g is None or d in g for *_, g in f)) for i, (gg, f) in enumerate(colonne) if d in gg)
            if attive:
                gruppi[attive].add(d)
        viaggi = collections.defaultdict(set)
        for attive, giorni in gruppi.items():
            v = unisci([f[:4] for i, quali in attive for f, q in zip(colonne[i][1], quali) if q])
            if v is not None:
                v = stazioni.senza_fine_doppia(v)
            if v is None:
                rapporto.salta(f"{chiave[0]}: ore diverse fra i quadri")
            elif troppo := stazioni.troppo_veloce(v):
                rapporto.salta(f"{chiave[0]}: {troppo}")
            elif len(v) >= 2:
                viaggi[v] |= giorni
        if viaggi:
            fuori[chiave] = viaggi
    return fuori


def della_colonna(p, c, cal, stazioni):
    """I giorni di una colonna e le sue caselle: [(stazione, è un arrivo, minuti, vincolo, solo in questi giorni o None)]."""
    no, ferme, dette = set(), {}, False
    si = cal.della_fascia(c.fascia)
    for n in c.note:
        a, b, f = cal.giorni(p.note.get(n, "?"))
        dette = dette or a is not None or bool(b)
        if a is not None:
            si = a if si is None else si & a
        no |= b
        for nome, g in f:
            ferme[stazioni.stretto(nome)] = g
    if c.fascia == {""} and not dette:
        raise NonCapita("fascia dei giorni senza segno e senza nota")
    fermate = []
    for nome, arrivo, minuti, segni, _, _ in c.ore:
        s = stazioni.di(nome)
        if s is None:
            raise NonCapita("stazione sconosciuta: " + nome)
        n = stazioni.stretto(nome)
        g = ferme.get(n)
        if g is None and ":" in segni:
            g = next((v for k, v in ferme.items() if k in n or n in k), None)
            if g is None:
                raise NonCapita(f"{nome}: ferma solo in certi giorni, ma non si dice quali")
        fermate.append((s, arrivo, minuti, (2 if "!" in segni else 0) | (1 if '"' in segni else 0), g))
    return (set(cal.tutti) if si is None else si) - no, fermate


def unisci(fermate):
    """Le caselle di un treno in un giorno, da quadri diversi: ((stazione, arriva, parte, vincolo), …) in ordine, o None se non
    tornano."""
    if not fermate:
        return ()
    minuti = sorted({m for _, _, m, _ in fermate})
    # Il treno comincia dopo il buco più lungo: così uno a cavallo della mezzanotte resta in fila (oltre le 24).
    buchi = [((minuti[(i + 1) % len(minuti)] - m) % 1440 or 1440, minuti[(i + 1) % len(minuti)]) for i, m in enumerate(minuti)]
    inizio = max(buchi)[1]
    ore, vincoli = collections.defaultdict(lambda: (set(), set())), collections.defaultdict(int)
    for s, arrivo, m, vincolo in fermate:
        ore[s][0 if arrivo else 1].add(inizio + (m - inizio) % 1440)
        vincoli[s] |= vincolo
    fuori = []
    for s, (arrivi, partenze) in ore.items():
        tutte = arrivi | partenze
        if max(tutte) - min(tutte) > 45 or len(arrivi) > 1:
            return None
        fuori.append((s, min(tutte), max(tutte), vincoli[s] % 3))
    fuori.sort(key=lambda x: (x[1], x[2]))
    if any(b[1] < a[2] for a, b in zip(fuori, fuori[1:])):
        return None
    return tuple(fuori)


# --- Il GTFS --------------------------------------------------------------------------------------------------------------------

def scrivi(percorso, corse_, stazioni, impresa, sito):
    """Un GTFS con solo quello che serve a costruisci_orari.py: lo «stop_code» è l'id del catalogo, i giorni sono uno per uno."""
    servizi, trips, orari, usate = {}, [], [], {}
    for (numero, bus), viaggi in sorted(corse_.items()):
        for n, (fermate, giorni) in enumerate(sorted(viaggi.items())):
            servizio = servizi.setdefault(tuple(sorted(giorni)), f"g{len(servizi)}")
            linea = "bus" if bus else "rv" if (numero, bus) in stazioni.veloci else "reg"
            tid = f"{numero}{'-bus' if bus else ''}-{n}"
            trips.append((linea, servizio, tid, numero if numero.isdigit() and not bus else ""))
            for k, (s, a, p, vincolo) in enumerate(fermate):
                usate[s] = stazioni.dove(s)
                orari.append((tid, f"{a // 60:02}:{a % 60:02}:00", f"{p // 60:02}:{p % 60:02}:00", s, k, int(vincolo == 1), int(vincolo == 2)))
    tabelle = {
        "agency.txt": [("agency_id", "agency_name", "agency_url", "agency_timezone"), ("1", impresa, sito, "Europe/Rome")],
        "routes.txt": [("route_id", "agency_id", "route_short_name", "route_type"), ("reg", "1", "REG", 2), ("rv", "1", "RV", 2), ("bus", "1", "BUS", 3)],
        "stops.txt": [("stop_id", "stop_code", "stop_name", "stop_lat", "stop_lon"), *((s, s, *d) for s, d in sorted(usate.items()))],
        "trips.txt": [("route_id", "service_id", "trip_id", "trip_short_name"), *trips],
        "stop_times.txt": [("trip_id", "arrival_time", "departure_time", "stop_id", "stop_sequence", "pickup_type", "drop_off_type"), *orari],
        "calendar_dates.txt": [("service_id", "date", "exception_type"), *((s, d.strftime("%Y%m%d"), 1) for g, s in servizi.items() for d in g)],
    }
    scrivi_tabelle(percorso, tabelle)


def scrivi_tabelle(percorso, tabelle):
    with zipfile.ZipFile(percorso, "w", zipfile.ZIP_DEFLATED) as z:
        for nome, righe in tabelle.items():
            b = io.StringIO()
            csv.writer(b, lineterminator="\n").writerows(righe)
            # Sempre la stessa data: due letture dello stesso PDF danno lo stesso file.
            z.writestr(zipfile.ZipInfo(nome, date_time=(1980, 1, 1, 0, 0, 0)), b.getvalue().encode("utf-8"), zipfile.ZIP_DEFLATED, 9)


def tabella(archivio, nome):
    return list(csv.reader(io.TextIOWrapper(archivio.open(nome), encoding="utf-8", newline="")))


def tieni_i_giorni_prima(vecchio, nuovo):
    """L'orario nuovo si pubblica qualche giorno prima di cominciare: fino ad allora valgono le corse di quello [vecchio], che si
    aggiungono al [nuovo]. Tutti e due sono scritti da [scrivi]. Restituisce quante corse aggiunge."""
    with zipfile.ZipFile(vecchio) as a, zipfile.ZipFile(nuovo) as b:
        va, vb = ({n: tabella(z, n) for n in z.namelist()} for z in (a, b))
    comincia = min(r[1] for r in vb["calendar_dates.txt"][1:])
    # I giorni passati non servono più: senza toglierli l'archivio crescerebbe a ogni orario nuovo.
    ieri = (datetime.date.today() - datetime.timedelta(days=1)).strftime("%Y%m%d")
    prima = [r for r in va["calendar_dates.txt"][1:] if ieri <= r[1] < comincia]
    servizi = {r[0] for r in prima}
    trips = [r for r in va["trips.txt"][1:] if r[1] in servizi]
    tid = {r[2] for r in trips}
    if not tid:
        return 0
    # Nomi nuovi e corti, che non si allungano se anche il vecchio aveva i suoi «prima».
    servizio = {s: f"prima-{i}" for i, s in enumerate(sorted(servizi))}
    corsa = {t: f"prima-{i}" for i, t in enumerate(sorted(tid))}
    vb["calendar_dates.txt"] += [[servizio[s], d, e] for s, d, e in prima]
    vb["trips.txt"] += [[l, servizio[s], corsa[t], n] for l, s, t, n in trips]
    vb["stop_times.txt"] += [[corsa[r[0]], *r[1:]] for r in va["stop_times.txt"][1:] if r[0] in corsa]
    note = {r[0] for r in vb["stops.txt"]}
    vb["stops.txt"] += [r for r in va["stops.txt"][1:] if r[0] not in note]
    scrivi_tabelle(nuovo, vb)
    return len(trips)


def gtfs(parole, uscita, pack):
    """Dalle parole del PDF al GTFS del [pack]. Errore se il file non è più come lo si conosce; altrimenti un riassunto."""
    d, pagine = parole, [Pagina(n, p, parole["caratteri"]) for n, p in enumerate(parole["pagine"])]
    fonte = pack["fonte"]
    cal = Calendario(*validita(d["pagine"], d["caratteri"]))
    stazioni = Stazioni(fonte["zona"], fonte.get("nomi", {}))
    rapporto = Rapporto()

    def tiene(p, c):
        return any(fonte["nota"] in p.note.get(n, "") for n in c.note) and bool(c.ore)
    for p in pagine:
        stazioni.veloci |= {(c.numero, False) for c in p.colonne if c.simbolo == "o"}
    trovate = corse(pagine, cal, stazioni, tiene, rapporto)
    al_giorno = collections.Counter(g for (_, bus), v in trovate.items() if not bus for giorni in v.values() for g in giorni)
    solito = sorted(al_giorno.get(g, 0) for g in cal.tutti if g not in cal.festivi and g.weekday() < 5)
    solito = solito[len(solito) // 2] if solito else 0
    strani = sum(len(p.strani) for p in pagine)
    print(f"  {pack['id']}: {cal.primo} – {cal.ultimo}, {rapporto.colonne} colonne, {len(trovate)} treni e bus, {solito} treni in un giorno feriale, "
          f"{sum(rapporto.saltate.values())} colonne saltate, {strani} caselle fuori posto")
    for perche, quante in rapporto.saltate.most_common(20):
        print(f"    saltate {quante}: {perche}")
    if rapporto.quota() > 0.05 or strani > 200:
        raise ValueError(f"il PDF non è più fatto come prima: {rapporto.quota():.0%} di colonne saltate, {strani} caselle fuori posto")
    if solito < fonte["minimo"]:
        raise ValueError(f"{solito} treni in un giorno feriale, ce ne vogliono almeno {fonte['minimo']}")
    scrivi(uscita, trovate, stazioni, pack["nome"], fonte["url"][0])
    return {"treni": len(trovate), "feriale": solito, "saltate": dict(rapporto.saltate)}


if __name__ == "__main__":
    quale = sys.argv[3] if len(sys.argv) > 3 else "tper"
    gtfs(leggi_parole(sys.argv[1]), sys.argv[2], next(p for p in json.load(open(os.path.join(QUI, "pack.json"), encoding="utf-8"))["pack"] if p["id"] == quale))
