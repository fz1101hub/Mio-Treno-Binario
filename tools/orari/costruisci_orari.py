"""Costruisce l'orario compatto di Mio Treno dai pack GTFS ufficiali, come fa Binario.

Uso (sempre con python3 -I, gli archivi scaricati sono dati non fidati):
    python3 -I tools/orari/costruisci_orari.py <cartella-archivi> <file-uscita> [AAAAMMGG-inizio]

Per ogni pack di pack.json: scarica l'archivio (se non c'è già nella cartella), controlla lo SHA-256, tiene le
linee ferroviarie (route_type 2 e 100-199) e i bus di linea dell'operatore (3, 200-299, 700-799), lega le fermate
alle stazioni del catalogo curato di Binario (per codice, come GtfsStationCodeIndex) e scrive un indice binario
che il core condiviso di Mio Treno legge su Android e iPhone. Formato: vedi Orario.kt.
"""

import csv
import datetime
import hashlib
import io
import json
import math
import os
import struct
import sys
import urllib.request
import zipfile

QUI = os.path.dirname(os.path.abspath(__file__))
GIORNI_MASSIMI = 400
LIMITE_BYTE = 400 * 1024 * 1024
FERROVIARI = {2} | set(range(100, 200))
BUS = {3} | set(range(200, 300)) | set(range(700, 800))


def epoca(aaaammgg):
    d = datetime.date(int(aaaammgg[0:4]), int(aaaammgg[4:6]), int(aaaammgg[6:8]))
    return (d - datetime.date(1970, 1, 1)).days


def minuti(ora):
    parti = ora.strip().split(":")
    if len(parti) < 2:
        return None
    return int(parti[0]) * 60 + int(parti[1])


def km(lat1, lon1, lat2, lon2):
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


def tabella(archivio, nome):
    if nome not in archivio.namelist():
        return
    info = archivio.getinfo(nome)
    if info.file_size > LIMITE_BYTE:
        raise SystemExit(f"{nome}: troppo grande ({info.file_size} byte)")
    with archivio.open(nome) as f:
        yield from csv.DictReader(io.TextIOWrapper(f, encoding="utf-8-sig", newline=""))


def scarica(pack, cartella):
    percorso = os.path.join(cartella, pack["id"] + ".zip")
    if not os.path.exists(percorso):
        richiesta = urllib.request.Request(pack["url"], headers={"User-Agent": "MioTreno-costruisci-orari"})
        with urllib.request.urlopen(richiesta, timeout=300) as r, open(percorso + ".tmp", "wb") as out:
            while True:
                blocco = r.read(1 << 20)
                if not blocco:
                    break
                out.write(blocco)
        os.replace(percorso + ".tmp", percorso)
    h = hashlib.sha256()
    with open(percorso, "rb") as f:
        for blocco in iter(lambda: f.read(1 << 20), b""):
            h.update(blocco)
    if h.hexdigest() != pack["sha256"]:
        raise SystemExit(f"{pack['id']}: SHA-256 diverso ({h.hexdigest()}), archivio rifiutato")
    return percorso


class Catalogo:
    def __init__(self):
        dati = json.load(open(os.path.join(QUI, "stazioni_curato.json"), encoding="utf-8"))
        self.stazioni = {s["id"]: s for s in dati["stations"]}
        per_luogo, per_codice = {}, {}
        for s in dati["stations"]:
            if s.get("trenitaliaLocationId"):
                per_luogo.setdefault(s["trenitaliaLocationId"].strip(), []).append(s)
            if s.get("railwayCode"):
                per_codice.setdefault(s["railwayCode"].strip(), []).append(s)
        self.per_luogo = {k: v[0] for k, v in per_luogo.items() if len(v) == 1}
        self.per_codice = {k: v[0] for k, v in per_codice.items() if len(v) == 1}
        italo = json.load(open(os.path.join(QUI, "italo_codici.json"), encoding="utf-8"))
        self.italo = {c["code"]: c["catalogueId"] for c in italo["codes"]}

    @staticmethod
    def vicina(s, lat, lon, massimo):
        if lat is None or s.get("latitude") is None:
            return True
        return km(lat, lon, s["latitude"], s["longitude"]) <= massimo

    def stazione(self, schema, codice, lat, lon):
        codice = (codice or "").strip()
        if not codice:
            return None
        if schema == "italo":
            return self.stazioni.get(self.italo.get(codice))
        if schema == "trenitalia" and len(codice) == 9 and codice.isdigit():
            s = self.per_luogo.get(codice)
            if s and self.vicina(s, lat, lon, 10.0):
                return s
            if codice.startswith("8300"):
                s = self.per_codice.get("S" + codice[4:])
                if s and (not s.get("trenitaliaLocationId") or s["trenitaliaLocationId"] == codice) and self.vicina(s, lat, lon, 3.0):
                    return s
        return None


class Indice:
    def __init__(self, giorno_zero, giorni):
        self.giorno_zero, self.giorni = giorno_zero, giorni
        self.stringhe, self.posizione = [], {}
        self.pack, self.nodi, self.nodo_di = [], [], {}
        self.servizi, self.corse = [], []
        self.f_nodo, self.f_arrivo, self.f_partenza, self.f_flag = [], [], [], []

    def s(self, testo):
        testo = testo or ""
        if testo not in self.posizione:
            self.posizione[testo] = len(self.stringhe)
            self.stringhe.append(testo)
        return self.posizione[testo]

    def nodo(self, chiave, codice, nome, lat, lon):
        if chiave not in self.nodo_di:
            self.nodo_di[chiave] = len(self.nodi)
            self.nodi.append((self.s(codice), self.s(nome), int(round((lat or 0) * 1e6)), int(round((lon or 0) * 1e6))))
        return self.nodo_di[chiave]

    def aggiungi(self, pack, percorso, catalogo):
        archivio = zipfile.ZipFile(percorso)
        if sum(i.file_size for i in archivio.infolist()) > 4 * LIMITE_BYTE:
            raise SystemExit(f"{pack['id']}: archivio troppo grande")
        indice_pack = len(self.pack)
        # Fermate: ogni fermata al nodo della sua stazione del catalogo, o a un nodo suo.
        fermate = {r["stop_id"]: r for r in tabella(archivio, "stops.txt")}
        nodo_fermata = {}
        for sid, r in fermate.items():
            if r.get("location_type", "") not in ("", "0"):
                continue
            madre = fermate.get(r.get("parent_station", ""), r)
            codice = r.get("stop_code") or madre.get("stop_code")
            lat = float(madre["stop_lat"]) if madre.get("stop_lat") else None
            lon = float(madre["stop_lon"]) if madre.get("stop_lon") else None
            st = catalogo.stazione(pack["codici"], codice, lat, lon)
            if st:
                nome = st["name"]
                if "tutte" in nome.lower():  # «Bari ( Tutte Le Stazioni )»: il nome della stazione è fra gli alias
                    nome = next((x for x in st.get("aliases", []) if "tutte" not in x.lower() and not x.isupper()), nome)
                nodo_fermata[sid] = self.nodo(st["id"], st["id"], nome, st.get("latitude"), st.get("longitude"))
            else:
                chiave = pack["id"] + ":" + (madre.get("stop_id") or sid)
                nodo_fermata[sid] = self.nodo(chiave, "", (madre.get("stop_name") or r.get("stop_name", "")).title(), lat, lon)
        # Linee: sigla e modo.
        linee = {}
        for r in tabella(archivio, "routes.txt"):
            try:
                tipo = int(r.get("route_type", "-1"))
            except ValueError:
                continue
            if tipo in FERROVIARI:
                modo = 0
            elif tipo in BUS:
                modo = 1
            else:
                continue
            breve = (r.get("route_short_name") or "").strip()
            sigla = pack.get("sigla") or (breve.split("_", 1)[1] if "_" in breve else breve) or "REG"
            if modo == 1:
                sigla = "BUS"
            linee[r["route_id"]] = (modo, sigla)
        # Servizi: bit per giorno.
        larghezza = (self.giorni + 7) // 8
        bit = {}

        def segna(servizio, giorno, acceso):
            i = giorno - self.giorno_zero
            if not 0 <= i < self.giorni:
                return
            b = bit.setdefault(servizio, bytearray(larghezza))
            if acceso:
                b[i // 8] |= 1 << (i % 8)
            else:
                b[i // 8] &= ~(1 << (i % 8)) & 0xFF
        giorni_settimana = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]
        for r in tabella(archivio, "calendar.txt"):
            inizio, fine = epoca(r["start_date"]), epoca(r["end_date"])
            for g in range(max(inizio, self.giorno_zero), min(fine, self.giorno_zero + self.giorni - 1) + 1):
                if r.get(giorni_settimana[(g + 3) % 7]) == "1":  # 1970-01-01 era giovedì
                    segna(r["service_id"], g, True)
        for r in tabella(archivio, "calendar_dates.txt"):
            segna(r["service_id"], epoca(r["date"]), r.get("exception_type") == "1")
        # Servizi uguali (molti, in Trenitalia: uno per corsa) diventano uno solo.
        servizio_di, uguali = {}, {}
        for nome, b in bit.items():
            if any(b):
                chiave = bytes(b)
                if chiave not in uguali:
                    uguali[chiave] = len(self.servizi)
                    self.servizi.append(chiave)
                servizio_di[nome] = uguali[chiave]
        # Corse.
        corse = {}
        for r in tabella(archivio, "trips.txt"):
            linea = linee.get(r.get("route_id"))
            servizio = servizio_di.get(r.get("service_id"))
            if linea is None or servizio is None:
                continue
            numero = (r.get("trip_short_name") or "").strip()
            corse[r["trip_id"]] = (servizio, linea, int(numero) if numero.isdigit() else -1, r.get("trip_headsign", ""))
        orari = {}
        for r in tabella(archivio, "stop_times.txt"):
            if r["trip_id"] not in corse or r["stop_id"] not in nodo_fermata:
                continue
            a, p = minuti(r.get("arrival_time", "")), minuti(r.get("departure_time", ""))
            if a is None and p is None:
                continue
            flag = (1 if r.get("pickup_type") == "1" else 0) | (2 if r.get("drop_off_type") == "1" else 0)
            orari.setdefault(r["trip_id"], []).append(
                (int(r["stop_sequence"]), nodo_fermata[r["stop_id"]], a if a is not None else p, p if p is not None else a, flag)
            )
        ultimo = self.giorno_zero
        for tid, righe in orari.items():
            if len(righe) < 2:
                continue
            righe.sort()
            servizio, (modo, sigla), numero, verso = corse[tid]
            if not verso:
                verso = self.stringhe[self.nodi[righe[-1][1]][1]]
            prima = len(self.f_nodo)
            for _, nodo, a, p, flag in righe:
                self.f_nodo.append(nodo)
                self.f_arrivo.append(a)
                self.f_partenza.append(p)
                self.f_flag.append(flag)
            self.corse.append((servizio, indice_pack, modo, numero, self.s(sigla), self.s(verso), prima, len(righe)))
        for b in uguali:
            for i in range(self.giorni - 1, -1, -1):
                if b[i // 8] >> (i % 8) & 1:
                    ultimo = max(ultimo, self.giorno_zero + i)
                    break
        self.pack.append((self.s(pack["id"]), self.s(pack["nome"]), self.s(pack["attribuzione"]), ultimo))
        legate = len({n for sid, n in nodo_fermata.items() if self.stringhe[self.nodi[n][0]]})
        print(f"{pack['id']}: {len(orari)} corse, {len(uguali)} servizi, {legate} stazioni del catalogo su {len(set(nodo_fermata.values()))}, ultimo giorno {datetime.date(1970, 1, 1) + datetime.timedelta(days=ultimo)}")

    def scrivi(self, uscita):
        if len(self.nodi) >= 65535:
            raise SystemExit("troppi nodi per l'indice a 16 bit")
        out = bytearray(b"MTO1")
        out += struct.pack("<iH", self.giorno_zero, self.giorni)
        out += struct.pack("<I", len(self.stringhe))
        for t in self.stringhe:
            b = t.encode("utf-8")[:65535]
            out += struct.pack("<H", len(b)) + b
        out += struct.pack("<H", len(self.pack))
        for p in self.pack:
            out += struct.pack("<IIIi", *p)
        out += struct.pack("<I", len(self.nodi))
        for n in self.nodi:
            out += struct.pack("<IIii", *n)
        larghezza = (self.giorni + 7) // 8
        out += struct.pack("<IH", len(self.servizi), larghezza)
        for b in self.servizi:
            out += b
        out += struct.pack("<I", len(self.corse))
        for c in self.corse:
            out += struct.pack("<IBBiIIIH", *c)
        n = len(self.f_nodo)
        out += struct.pack("<I", n)
        out += struct.pack(f"<{n}H", *self.f_nodo)
        out += struct.pack(f"<{n}H", *[min(x, 65535) for x in self.f_arrivo])
        out += struct.pack(f"<{n}H", *[min(x, 65535) for x in self.f_partenza])
        out += bytes(self.f_flag)
        with open(uscita, "wb") as f:
            f.write(out)
        print(f"orario: {len(self.nodi)} nodi, {len(self.corse)} corse, {n} fermate, {len(out)} byte")


def main():
    if len(sys.argv) < 3:
        raise SystemExit(__doc__)
    cartella, uscita = sys.argv[1], sys.argv[2]
    inizio = epoca(sys.argv[3]) if len(sys.argv) > 3 else (datetime.date.today() - datetime.date(1970, 1, 1)).days - 1
    os.makedirs(cartella, exist_ok=True)
    elenco = json.load(open(os.path.join(QUI, "pack.json"), encoding="utf-8"))["pack"]
    catalogo = Catalogo()
    indice = Indice(inizio, GIORNI_MASSIMI)
    for pack in elenco:
        indice.aggiungi(pack, scarica(pack, cartella), catalogo)
    indice.scrivi(uscita)


if __name__ == "__main__":
    main()
