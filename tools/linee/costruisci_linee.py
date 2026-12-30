#!/usr/bin/env python3
"""Costruisce linee.bin: il tracciato vero delle linee, le gallerie e quello che si vede dal finestrino, da che lato.

Uso: costruisci_linee.py <orario.bin> <cartella-estratti> <cartella-terreno> <uscita.bin> [<rapporto.txt>]

Formato «MTL1», little endian; «n» è un intero a lunghezza variabile (7 bit per byte, il più basso prima), «z» lo stesso con il segno (zigzag):
- intestazione: "MTL1", i32 giorno (dal 1970-01-01);
- luoghi: n quanti, poi per ognuno u8 genere (GENERI), u8 importanza, i32 lat e lon in centomillesimi di grado, u8 quanti nomi, e per ogni nome u8 lingua
  (0 it, 1 en, 2 fr, 3 es, 4 de, 5 pt), n lunghezza e UTF-8;
- stazioni: n quante, poi n lunghezza e UTF-8 del codice (lo stesso di orario.bin), n quanti nodi, poi i nodi (n);
- tratti: n quanti, poi per ognuno: n nodo di partenza, n nodo di arrivo, n metri, n decimi di secondo per i treni normali, n per quelli veloci, u8 direzione di
  partenza e u8 di arrivo (256 = giro intero, da est in senso antiorario), n punti, i32 lat e lon del primo, z le differenze degli altri;
  n gallerie, poi z inizio dopo la fine di prima e n lunghezza, in decine di metri;
  n viste, poi per ognuna n inizio e n lunghezza in centinaia di metri, n luogo * 2 + lato (0 sinistra, 1 destra, nel verso del tratto);
  n chilometri di montagne, poi u8 per ognuno: bit 0-1 quanto si alzano a sinistra, bit 2-3 a destra.
"""
import datetime
import json
import math
import os
import re
import struct
import sys
import time

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import vista  # noqa: E402
from orario_bin import leggi  # noqa: E402
from rete import Rete, angolo  # noqa: E402

# Le stesse di Linee.kt e Finestrino.kt: oltre quest'angolo il treno riparte al contrario, e di quanto può essere più lunga la strada che tira dritto.
INVERSIONE = 72 / 256 * 2 * math.pi
GIRO_MASSIMO = 8000.0
GENERI = ["mare", "laguna", "lago", "montagna", "castello", "abbazia", "santuario", "archeologia", "villa", "faro", "torre", "ponte", "isola", "borgo"]
LINGUE = ["it", "en", "fr", "es", "de", "pt"]


def n(v):
    b = bytearray()
    v = int(v)
    assert v >= 0, v
    while v >= 128:
        b.append(v & 127 | 128)
        v >>= 7
    b.append(v)
    return bytes(b)


def z(v):
    v = int(v)
    return n(v * 2 if v >= 0 else -v * 2 - 1)


def testo(s):
    b = s.encode("utf-8")
    return n(len(b)) + b


def km(p, q):
    return math.hypot((p[3] - q[3]) * 111.32 * math.cos(math.radians(p[2])), (p[2] - q[2]) * 110.574)


def percorsi(orario, binari, dici):
    nodi, coppie, terne = leggi(orario)
    usate = {x for a, b, _ in coppie for x in (a, b)}
    r = Rete(binari)
    dici(f"pezzi mancanti cuciti: {r.cuci()}")
    r.aggancia([(p[2], p[3]) if i in usate else (0.0, 0.0) for i, p in enumerate(nodi)])
    r.contrai()
    r.prepara()
    senza, strani, buoni = [], [], 0
    capi = {}
    r.fatti = {}
    for (a, b, v), (minuti, sigle) in sorted(coppie.items(), key=lambda x: km(nodi[x[0][0]], nodi[x[0][1]])):
        p = r.percorso(a, b, v)
        d = km(nodi[a], nodi[b])
        if p is None:
            senza.append((nodi[a][1], nodi[b][1], round(d)))
            continue
        lungo = float(r.lungo[p >> 1].sum()) / 1000
        # Un giro assurdo vuol dire che in OpenStreetMap manca un pezzo: meglio non sapere. Ma se il treno ci mette il tempo di quel giro è quello vero: da
        # Trieste a Villa Opicina, quattro chilometri più in alto, si passa da Aurisina.
        if lungo > d * 2.6 + 8 and lungo > minuti * 1.25 or minuti >= 4 and lungo / minuti * 60 > (310 if v else 185):
            strani.append((nodi[a][1], nodi[b][1], round(d), round(lungo), minuti))
            continue
        r.usato[p >> 1] = True
        r.fatti[(a, b, v)] = p
        capi.setdefault(a, set()).add(int(r.da[p[0]]))
        capi.setdefault(b, set()).add(int(r.a[p[-1]]))
        buoni += 1
    dici(f"coppie di fermate: {buoni} sui binari, {len(senza)} fuori (estero, metropolitane, traghetti), {len(strani)} scartate")
    dici("  fuori: " + "; ".join(f"{a}–{b}" for a, b, d in senza if d < 60)[:3000])
    raccordi(nodi, terne, r, capi, dici)
    dici("  scartate: " + "; ".join(f"{a}–{b} {d} km → {l} km in {m} min" for a, b, d, l, m in strani))
    return nodi, coppie, r, capi


def raccordi(nodi, terne, r, capi, dici):
    """Dove le due strade più corte farebbero invertire un treno che si ferma due minuti, si aggiunge quella che tira dritto, se c'è: a Pisa chi va da Genova
    a Livorno esce dall'altra parte della stazione e torna indietro con un raccordo. Nell'app la sceglie Finestrino.strade."""
    def strada(a, b, v):
        p = r.fatti.get((min(a, b), max(a, b), v))
        return p if p is None or a < b else p[::-1] ^ 1

    def lungo(p):
        return float(r.lungo[p >> 1].sum())

    trovati = {}
    for a, b, c, v in sorted(terne):
        p, q = strada(a, b, v), strada(b, c, v)
        if p is None or q is None or angolo(r.dir_da[q[0]], r.dir_a[p[-1]]) <= INVERSIONE:
            continue
        prove = []
        x = r.percorso(b, c, v, r.dir_a[p[-1]])
        if x is not None and lungo(x) <= lungo(q) + GIRO_MASSIMO:
            prove.append((lungo(x) - lungo(q), 1, x))
        x = r.percorso(b, a, v, r.dir_da[q[0]] + math.pi)
        if x is not None and lungo(x) <= lungo(p) + GIRO_MASSIMO:
            prove.append((lungo(x) - lungo(p), 0, x))
        if not prove:
            continue
        piu, _, x = min(prove, key=lambda k: k[:2])
        r.usato[x >> 1] = True
        capi.setdefault(b, set()).add(int(r.da[x[0]]))
        trovati.setdefault(b, []).append((nodi[a][1], nodi[c][1], round(piu / 1000, 1)))
    dici("  tirano dritto: " + "; ".join(f"{nodi[b][1]} ({len(l)}: {l[0][0]} → {l[0][1]}, {l[0][2]} km in più)" for b, l in sorted(trovati.items())))


def unisci(r, capi):
    """I tratti usati, uniti fra un bivio (o una fermata) e l'altro: [(nodi, vie)]."""
    fissi = {x for s in capi.values() for x in s}
    per_nodo = {}
    usati = [int(i) for i in np.nonzero(r.usato)[0]]
    for i in usati:
        for x in (r.tratti[i][0][0], r.tratti[i][0][-1]):
            per_nodo.setdefault(x, []).append(i)
    fermo = {x for x, v in per_nodo.items() if len(v) != 2 or x in fissi}
    visti, fuori = set(), []
    for x in sorted(fermo):
        for i in per_nodo[x]:
            if i in visti:
                continue
            nodi, vie, qui, t = [x], [], x, i
            while True:
                visti.add(t)
                tn, tv = r.tratti[t]
                if tn[0] != qui:
                    tn, tv = tn[::-1], tv[::-1]
                nodi += tn[1:]
                vie += tv
                qui = tn[-1]
                if qui in fermo:
                    break
                altri = [j for j in per_nodo[qui] if j not in visti]
                if not altri:
                    break
                t = altri[0]
            fuori.append((nodi, vie))
    return fuori


def semplifica(p, tolleranza):
    """Douglas-Peucker su punti in metri; gli indici tenuti."""
    tieni = {0, len(p) - 1}
    pila = [(0, len(p) - 1)]
    while pila:
        a, b = pila.pop()
        if b - a < 2:
            continue
        d = p[b] - p[a]
        l = math.hypot(*d)
        q = p[a + 1:b] - p[a]
        dist = np.abs(q[:, 0] * d[1] - q[:, 1] * d[0]) / l if l > 0 else np.hypot(q[:, 0], q[:, 1])
        i = int(dist.argmax())
        if dist[i] > tolleranza:
            tieni.add(a + 1 + i)
            pila += [(a, a + 1 + i), (a + 1 + i, b)]
    return sorted(tieni)


class Tratto:
    def __init__(self, r, nodi, vie):
        self.nodi, self.vie = nodi, vie
        lat0 = r.lat[nodi[0]]
        k = 111320 * math.cos(math.radians(lat0))
        self.lon = np.array([r.lon[x] for x in nodi])
        self.lat = np.array([r.lat[x] for x in nodi])
        self.p = np.column_stack(((self.lon - self.lon[0]) * k, (self.lat - lat0) * 110574))
        passi = np.array([r.metri(nodi[i], nodi[i + 1]) for i in range(len(vie))])
        self.a = np.concatenate(([0.0], np.cumsum(passi)))
        self.metri = float(self.a[-1])
        from rete import velocita
        self.costo = [sum(p * 3.6 / velocita(r.vie[v][0], f) for p, v in zip(passi, vie)) for f in (False, True)]
        self.dir_da = r.direzione(nodi)
        self.dir_a = r.direzione(nodi[::-1]) + math.pi
        self.gallerie = []
        for i, v in enumerate(vie):
            t = r.vie[v][0].get("tunnel")
            if t and t not in ("no", "culvert", "building_passage", "avalanche_protector"):
                if self.gallerie and self.a[i] - self.gallerie[-1][1] < 60:
                    self.gallerie[-1][1] = float(self.a[i + 1])
                else:
                    self.gallerie.append([float(self.a[i]), float(self.a[i + 1])])
        self.gallerie = [g for g in self.gallerie if g[1] - g[0] >= 80]
        # Un punto ogni cento metri, a metà del suo pezzo.
        m = max(1, round(self.metri / vista.PASSO))
        s = (np.arange(m) + 0.5) * self.metri / m
        self.s = s
        self.slon = np.interp(s, self.a, self.lon)
        self.slat = np.interp(s, self.a, self.lat)
        avanti = np.minimum(s + 120, self.metri)
        dietro = np.maximum(s - 120, 0)
        self.rotta = np.arctan2(np.interp(avanti, self.a, self.p[:, 1]) - np.interp(dietro, self.a, self.p[:, 1]),
                                np.interp(avanti, self.a, self.p[:, 0]) - np.interp(dietro, self.a, self.p[:, 0]))
        self.sotto = np.zeros(m, bool)
        for a, b in self.gallerie:
            self.sotto |= (s >= a) & (s <= b)


def importanza(l):
    """Da 0 a 255: quanto vale la pena alzare gli occhi."""
    base = {"montagna": 40, "castello": 45, "abbazia": 40, "santuario": 30, "archeologia": 45, "villa": 30, "faro": 30, "torre": 30, "ponte": 25, "isola": 60, "borgo": 90}[l["genere"]]
    return min(250, int(base + 34 * math.log2(1 + l["voci"] / 3)))


def main():
    orario, estratti, dem, uscita = sys.argv[1:5]
    righe = []

    def dici(s):
        print(s, flush=True)
        righe.append(s)

    t0 = time.time()
    nodi, coppie, r, capi = percorsi(orario, os.path.join(estratti, "binari.json.gz"), dici)
    tratti = [Tratto(r, a, b) for a, b in unisci(r, capi)]
    dici(f"tratti: {len(tratti)}, {sum(t.metri for t in tratti) / 1000:.0f} km, {sum(len(t.gallerie) for t in tratti)} gallerie per {sum(b - a for t in tratti for a, b in t.gallerie) / 1000:.0f} km")
    q, acqua = vista.terreno(dem)
    nomi_laghi = vista.laghi(os.path.join(estratti, "laghi.json.gz"), acqua)
    dici(f"terreno pronto in {time.time() - t0:.0f} s")

    inizio = np.cumsum([0] + [len(t.s) for t in tratti])
    lon, lat = np.concatenate([t.slon for t in tratti]), np.concatenate([t.slat for t in tratti])
    rotta = np.concatenate([t.rotta for t in tratti])
    quota = np.concatenate([vista.quota_binari(q, t.slon, t.slat, t.sotto) for t in tratti])
    vedo, quanto, monti = np.zeros((len(lon), 2), np.int32), np.zeros((len(lon), 2)), np.zeros((len(lon), 2))
    vista.raggi(q, acqua, lon, lat, quota, rotta, 40000.0, vedo, quanto, monti)
    dici(f"raggi su {len(lon)} punti in {time.time() - t0:.0f} s")

    luoghi = [{"genere": "mare", "importanza": 200, "lat": 0.0, "lon": 0.0, "nomi": {}}]
    viste = [[] for _ in tratti]
    dove_lago = {}
    for i, t in enumerate(tratti):
        a, b = inizio[i], inizio[i + 1]
        for lato in (0, 1):
            for w in set(vedo[a:b, lato][quanto[a:b, lato] >= SOGLIA_ACQUA].tolist()) - {0}:
                si = (vedo[a:b, lato] == w) & (quanto[a:b, lato] >= SOGLIA_ACQUA)
                for x, y in vista.intervalli(si, 3, 3):
                    if w == vista.MARE:
                        k = 0
                    else:
                        if w not in dove_lago:
                            nome, area = nomi_laghi[w]
                            if area < 0.4 or re.match(r"(?i)(cassa|vasca|bacino di (laminazione|espansione)|depurator)", nome):
                                continue
                            dove_lago[w] = len(luoghi)
                            luoghi.append({"genere": "laguna" if "lagun" in nome.lower() else "lago", "importanza": min(240, int(90 + 22 * math.log2(1 + area))), "lat": 0.0, "lon": 0.0, "nomi": {"it": nome[:1].upper() + nome[1:]}})
                        k = dove_lago[w]
                    viste[i].append((x, y - x + 1, k, lato))

    trovati = 0
    for l in vista.scegli(json.load(open(os.path.join(estratti, "luoghi.json"), encoding="utf-8"))):
        c = vista.luogo_va_bene(l, q, acqua)
        if c is None:
            continue
        dx = (lon - l["lon"]) * 111320 * math.cos(math.radians(l["lat"]))
        dy = (lat - l["lat"]) * 110574
        d = np.hypot(dx, dy)
        idx = np.nonzero((d < c["raggio"]) & (d > 60) & ~np.isnan(quota))[0]
        if not len(idx):
            continue
        verso = np.arctan2(-dy[idx], -dx[idx]) - rotta[idx]
        verso = (verso + math.pi) % (2 * math.pi) - math.pi
        di_lato = (np.abs(verso) > math.radians(28)) & (np.abs(verso) < math.radians(140))
        idx, verso = idx[di_lato], verso[di_lato]
        if "base" in c:
            # Un edificio si riconosce se è in alto o vicino.
            alto = (c["base"] - quota[idx] > c["sporge"] + d[idx] * 0.012) | (d[idx] < c["vicino"])
            idx, verso = idx[alto], verso[alto]
        si = np.zeros((len(lon), 2), bool)
        for j, v in zip(idx, verso):
            if vista.si_vede(q, lon[j], lat[j], quota[j], l["lon"], l["lat"], c["quota"], 160.0, c["resto"]):
                si[j, 1 if v < 0 else 0] = True
        toccati = sorted({int(x) for x in np.searchsorted(inizio, np.nonzero(si.any(axis=1))[0], side="right") - 1})
        k = None
        for i in toccati:
            for lato in (0, 1):
                for x, y in vista.intervalli(si[inizio[i]:inizio[i + 1], lato], 4, 4):
                    if k is None:
                        k = len(luoghi)
                        luoghi.append({"genere": l["genere"], "importanza": importanza(l), "lat": l["lat"], "lon": l["lon"], "nomi": {k: v[:1].upper() + v[1:] for k, v in ({"it": l["nome"]} | l.get("nomi", {})).items() if "(" not in v and "," not in v}, "id": l["id"]})
                        trovati += 1
                    viste[i].append((x, y - x + 1, k, lato))
    dici(f"luoghi che si vedono: {trovati} più {len(dove_lago)} laghi, in {time.time() - t0:.0f} s")
    dici(f"mare in vista per {sum(v[1] for i in range(len(tratti)) for v in viste[i] if v[2] == 0) / 10:.0f} km")

    b = bytearray(b"MTL1" + struct.pack("<i", (datetime.date.today() - datetime.date(1970, 1, 1)).days))
    b += n(len(luoghi))
    for l in luoghi:
        b += struct.pack("<BBii", GENERI.index(l["genere"]), l["importanza"], round(l["lat"] * 1e5), round(l["lon"] * 1e5))
        nomi = [(LINGUE.index(k), v) for k, v in l["nomi"].items() if k == "it" or v != l["nomi"].get("it")]
        b += bytes([len(nomi)])
        for g, v in nomi:
            b += bytes([g]) + testo(v)
    numero = {}
    for t in tratti:
        for x in (t.nodi[0], t.nodi[-1]):
            numero.setdefault(x, len(numero))
    con = [(nodi[s][0], [numero[x] for x in v if x in numero]) for s, v in sorted(capi.items()) if nodi[s][0]]
    b += n(len(con))
    for codice, sue in con:
        b += testo(codice) + n(len(sue)) + b"".join(n(x) for x in sue)
    b += n(len(tratti))
    parti = dict.fromkeys(("testa", "punti", "gallerie", "viste", "monti"), 0)
    for i, t in enumerate(tratti):
        prima = len(b)
        b += n(numero[t.nodi[0]]) + n(numero[t.nodi[-1]]) + n(round(t.metri)) + n(round(t.costo[0] * 10)) + n(round(t.costo[1] * 10))
        b += bytes([round(d / (2 * math.pi) * 256) % 256 for d in (t.dir_da, t.dir_a)])
        parti["testa"] += len(b) - prima
        prima = len(b)
        tieni = semplifica(t.p, 25.0)
        la, lo = [round(t.lat[j] * 1e5) for j in tieni], [round(t.lon[j] * 1e5) for j in tieni]
        b += n(len(tieni)) + struct.pack("<ii", la[0], lo[0])
        for j in range(1, len(tieni)):
            b += z(la[j] - la[j - 1]) + z(lo[j] - lo[j - 1])
        parti["punti"] += len(b) - prima
        prima = len(b)
        b += n(len(t.gallerie))
        fine = 0
        for x, y in t.gallerie:
            b += z(round(x / 10) - fine) + n(round((y - x) / 10))
            fine = round(x / 10) + round((y - x) / 10)
        parti["gallerie"] += len(b) - prima
        prima = len(b)
        b += n(len(viste[i]))
        for x, l, k, lato in sorted(viste[i]):
            b += n(x) + n(l) + n(k * 2 + lato)
        parti["viste"] += len(b) - prima
        prima = len(b)
        celle = math.ceil(len(t.s) / 10)
        b += n(celle)
        m = monti[inizio[i]:inizio[i + 1]]
        for j in range(celle):
            v = np.median(m[j * 10:(j + 1) * 10], axis=0)
            g = [0 if x < 0.03 else 1 if x < 0.06 else 2 if x < 0.11 else 3 for x in v]
            b.append(g[0] | g[1] << 2)
        parti["monti"] += len(b) - prima
    open(uscita, "wb").write(b)
    dici(f"linee.bin: {len(b)} byte {parti}, {len(luoghi)} luoghi, {len(con)} stazioni, {len(numero)} nodi, in {time.time() - t0:.0f} s")
    if len(sys.argv) > 5:
        open(sys.argv[5], "w", encoding="utf-8").write("\n".join(righe) + "\n")
    return tratti, luoghi, viste, monti, inizio, nodi, r


SOGLIA_ACQUA = 0.9

if __name__ == "__main__":
    main()
