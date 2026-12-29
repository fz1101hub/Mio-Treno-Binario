"""Che cosa si vede dal finestrino, da che lato: per ogni punto della linea si guarda sul modello del terreno se fra il treno e il mare, un lago, un
castello o una montagna c'è qualcosa in mezzo."""
import glob
import gzip
import json
import math
import os
import re

import numpy as np
from numba import njit

SUD, NORD, OVEST, EST, LATO = 35, 48, 6, 19, 1200
MARE = 1
PASSO = 100.0
OCCHIO = 3.2


def terreno(cartella):
    """Il mosaico delle quote in metri (NORD in alto) e la maschera dell'acqua: 1 mare, da 2 i laghi."""
    righe, colonne = (NORD - SUD) * LATO, (EST - OVEST) * LATO
    z = np.zeros((righe, colonne), np.float32)
    acqua = np.zeros((righe, colonne), np.uint16)
    acqua[:] = MARE
    for f in glob.glob(os.path.join(cartella, "N*.u16.gz")):
        m = re.match(r"N(\d+)E(\d+)\.", os.path.basename(f))
        la, lo = int(m[1]), int(m[2])
        q = np.frombuffer(gzip.open(f).read(), np.uint16).reshape(LATO, LATO)
        r, c = (NORD - 1 - la) * LATO, (lo - OVEST) * LATO
        z[r:r + LATO, c:c + LATO] = q / 10.0 - 100.0
        acqua[r:r + LATO, c:c + LATO] = q == 1000
    aperto(acqua)
    return z, acqua


@njit
def aperto(acqua):
    """Il mare è l'acqua a quota zero che arriva fino al bordo o al largo; le pozze isolate a quota zero no."""
    righe, colonne = acqua.shape
    pila = []
    for r0, c0 in ((9600, 3600), (4800, 9600), (13200, 9600), (12000, 14400), (6600, 11400), (3300, 8280), (4680, 3000)):
        if acqua[r0, c0] == 1:
            pila.append((r0, c0))
            acqua[r0, c0] = 9
    while pila:
        r, c = pila.pop()
        for dr, dc in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            a, b = r + dr, c + dc
            if 0 <= a < righe and 0 <= b < colonne and acqua[a, b] == 1:
                acqua[a, b] = 9
                pila.append((a, b))
    for r in range(righe):
        for c in range(colonne):
            acqua[r, c] = 1 if acqua[r, c] == 9 else 0


@njit
def riempi(acqua, xs, ys, quale):
    """Il poligono (in caselle) sulla maschera, a righe."""
    y0, y1 = int(np.floor(ys.min())), int(np.ceil(ys.max()))
    n = len(xs)
    for r in range(max(0, y0), min(acqua.shape[0] - 1, y1) + 1):
        tagli = []
        y = r + 0.5
        for i in range(n - 1):
            a, b = ys[i], ys[i + 1]
            if (a <= y) != (b <= y):
                tagli.append(xs[i] + (y - a) / (b - a) * (xs[i + 1] - xs[i]))
        tagli.sort()
        for j in range(0, len(tagli) - 1, 2):
            for c in range(max(0, int(np.ceil(tagli[j] - 0.5))), min(acqua.shape[1] - 1, int(np.floor(tagli[j + 1] - 0.5))) + 1):
                acqua[r, c] = quale


def laghi(percorso, acqua):
    """Segna i laghi sulla maschera; {numero: (nome, area)}."""
    nomi = {}
    for i, l in enumerate(sorted(json.load(gzip.open(percorso)), key=lambda l: l["area"])):
        k = i + 2
        for a in l["anelli"]:
            p = np.array(a)
            riempi(acqua, (p[:, 0] - OVEST) * LATO, (NORD - p[:, 1]) * LATO, k)
        nomi[k] = (l["nome"], l["area"])
    return nomi


@njit
def raggi(z, acqua, lon, lat, quota, rotta, raggio, visto_acqua, quanto, monti):
    """Per ogni punto e lato (0 sinistra, 1 destra): l'acqua che si vede di più, quanta, e di quanto le montagne lontane superano l'orizzonte."""
    righe, colonne = z.shape
    angoli = np.array((40.0, 55.0, 70.0, 82.0, 90.0, 98.0, 110.0, 125.0, 140.0)) * np.pi / 180
    for i in range(len(lon)):
        if np.isnan(quota[i]):
            continue
        ky = LATO / 110574.0
        kx = LATO / (111320.0 * np.cos(lat[i] * np.pi / 180))
        r0, c0 = (NORD - lat[i]) * LATO, (lon[i] - OVEST) * LATO
        for lato in range(2):
            conto = {}
            conto[0] = 0.0
            alto = 0.0
            for g in angoli:
                b = rotta[i] + (-g if lato == 1 else g)
                dx, dy = np.cos(b) * kx, -np.sin(b) * ky
                massimo = -1e9
                d = 140.0
                aqui = 0.0
                chi = 0
                lontano = -1e9
                while d < raggio:
                    r, c = int(r0 + dy * d), int(c0 + dx * d)
                    if r < 0 or c < 0 or r >= righe or c >= colonne:
                        break
                    # La curvatura della Terra, con la rifrazione.
                    s = (z[r, c] - d * d * 6.8e-8 - quota[i]) / d
                    w = acqua[r, c]
                    if w > 0 and s >= massimo - 1e-5 and d < 15000.0:
                        aqui += 1.0
                        if chi == 0:
                            chi = w
                        conto[w] = conto.get(w, 0.0) + (1.0 if d < 1500 else 0.5 if d < 5000 else 0.25)
                    if s > massimo:
                        massimo = s
                    if d > 5000.0 and s >= massimo - 1e-9 and w == 0 and z[r, c] - quota[i] > 500.0:
                        lontano = max(lontano, s)
                    d += 60.0 if d < 3000 else 120.0 if d < 12000 else 300.0
                alto += max(0.0, lontano)
            meglio, m = 0, 0.0
            for k in conto:
                if k > 0 and conto[k] > m:
                    meglio, m = k, conto[k]
            visto_acqua[i, lato] = meglio
            quanto[i, lato] = m / len(angoli)
            monti[i, lato] = alto / len(angoli)


@njit
def si_vede(z, lon, lat, quota, blon, blat, bquota, vicino, resto):
    """Dal punto si vede il bersaglio alto [bquota]? Si salta il primo tratto vicino ai binari e l'ultimo intorno al bersaglio."""
    k = 111320.0 * np.cos(lat * np.pi / 180)
    dx, dy = (blon - lon) * k, (blat - lat) * 110574.0
    d = np.hypot(dx, dy)
    if d < 1:
        return False
    pendenza = (bquota - d * d * 6.8e-8 - quota) / d
    ux, uy = dx / d / k, dy / d / 110574.0
    x = vicino
    while x < d - resto:
        r, c = int((NORD - (lat + uy * x)) * LATO), int((lon + ux * x - OVEST) * LATO)
        if r < 0 or c < 0 or r >= z.shape[0] or c >= z.shape[1]:
            return False
        if (z[r, c] - x * x * 6.8e-8 - quota) / x > pendenza:
            return False
        x += 45.0 if x < 4000 else 90.0 if x < 15000 else 200.0
    return True


def quota_binari(z, lon, lat, galleria):
    """La quota degli occhi: la superficie sotto i binari senza le case e gli alberi (si tiene la parte bassa intorno), più il treno."""
    r = np.clip(((NORD - lat) * LATO).astype(int), 0, z.shape[0] - 1)
    c = np.clip(((lon - OVEST) * LATO).astype(int), 0, z.shape[1] - 1)
    q = z[r, c].astype(float)
    n = len(q)
    fuori = np.empty(n)
    for i in range(n):
        vicini = [q[j] for j in range(max(0, i - 4), min(n, i + 5)) if not galleria[j]]
        fuori[i] = np.nan if galleria[i] or not vicini else sorted(vicini)[int(len(vicini) * 0.35)] + OCCHIO
    return fuori


def intervalli(si, buco, minimo):
    """[(inizio, fine)] dei punti accesi, uniti se il buco è di pochi punti."""
    fuori = []
    for i in np.nonzero(si)[0]:
        if fuori and i - fuori[-1][1] <= buco + 1:
            fuori[-1][1] = int(i)
        else:
            fuori.append([int(i), int(i)])
    return [(a, b) for a, b in fuori if b - a + 1 >= minimo]


@njit
def isola(z, acqua, r0, c0, massimo):
    """(caselle, quota più alta) della terra intorno, fermandosi all'acqua; più di [massimo] caselle: non è un'isola (o l'acqua non si vede)."""
    trovata = False
    for q in range(12):
        for r in range(r0 - q, r0 + q + 1):
            for c in range(c0 - q, c0 + q + 1):
                if not trovata and acqua[r, c] == 0:
                    r0, c0, trovata = r, c, True
    if not trovata:
        return 0, 0.0
    visti = {(r0, c0)}
    pila = [(r0, c0)]
    alto = z[r0, c0]
    while pila and len(visti) <= massimo:
        r, c = pila.pop()
        alto = max(alto, z[r, c])
        for dr, dc in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = (r + dr, c + dc)
            if n not in visti and acqua[n[0], n[1]] == 0:
                visti.add(n)
                pila.append(n)
    return len(visti), float(alto)


def scegli(luoghi):
    """Un luogo solo dove ce ne sono tanti insieme: Assisi e non le sue chiese, Pompei e non le sue case, il Vesuvio e non il monte Somma."""
    tenuti = []
    for l in sorted(luoghi, key=lambda l: (l["genere"] != "borgo", -l["voci"])):
        if "(" in l["nome"]:
            continue
        vicino = 6000 if l["genere"] == "montagna" else 550
        copre = False
        for t in tenuti:
            if abs(t["lat"] - l["lat"]) > 0.06:
                continue
            d = math.hypot((t["lon"] - l["lon"]) * 111320 * math.cos(math.radians(l["lat"])), (t["lat"] - l["lat"]) * 110574)
            if l["genere"] == "montagna":
                copre = t["genere"] == "montagna" and d < vicino
            elif t["genere"] == "borgo":
                copre = d < 1300 and l["voci"] < 40
            else:
                copre = t["genere"] != "montagna" and d < vicino
            if copre:
                break
        if not copre:
            tenuti.append(l)
    return tenuti


def luogo_va_bene(l, z, acqua):
    """Quanto lontano si cerca un luogo, quanto è alto e quanto deve sporgere; None se dal treno non è mai riconoscibile."""
    g, voci, nome = l["genere"], l["voci"], l["nome"]
    if g == "montagna":
        r = int((NORD - l["lat"]) * LATO)
        c = int((l["lon"] - OVEST) * LATO)
        if not (0 <= r < z.shape[0] and 0 <= c < z.shape[1]):
            return None
        cima = float(z[max(0, r - 4):r + 5, max(0, c - 4):c + 5].max())
        if re.match(r"(?i)(alpi|appennin|dolomiti|prealpi|colli |massiccio|gruppo|catena|monti |sibillini|apuane|madonie|nebrodi|carso)", nome) or cima < 400:
            return None
        return {"raggio": min(70000.0, 18000.0 + voci * 900.0), "quota": cima - 5, "resto": 500.0}
    if re.match(r"(?i)(mura |centro storico|provincia|diocesi|via |piazza|museo|galleria|battaglia|necropoli|catacomb|ipogeo|grotta|teatro|terme|foro |circo|villa romana|domus|aqua |acquedotto|aquedotto|porta |batteria |complesso |parco |secche )", nome):
        return None
    raggio, alto = {"castello": (3500.0, 12.0), "abbazia": (3000.0, 14.0), "santuario": (3500.0, 20.0), "archeologia": (1200.0, 8.0), "villa": (900.0, 10.0),
                    "faro": (4000.0, 20.0), "torre": (4000.0, 25.0), "ponte": (1200.0, 5.0), "isola": (45000.0, 0.0), "borgo": (6000.0, 8.0)}[g]
    if g in ("abbazia", "santuario") and voci >= 12:
        raggio *= 2
    if g == "castello" and voci >= 10:
        raggio *= 1.6
    r, c = int((NORD - l["lat"]) * LATO), int((l["lon"] - OVEST) * LATO)
    if not (2 <= r < z.shape[0] - 2 and 2 <= c < z.shape[1] - 2):
        return None
    if g == "isola":
        caselle, cima = isola(z, acqua, r, c, 45000)
        if not 2 <= caselle <= 45000:
            return None
        # Un'isola piatta si riconosce solo da vicino; Capri da quaranta chilometri.
        return {"raggio": min(raggio, 5000.0 + max(0.0, cima - 15) * 130), "quota": max(cima * 0.6, 3.0), "resto": 150.0 + 45.0 * math.sqrt(caselle)}
    # Le chiese e le ville di città sono coperte dalle case: contano solo quelle in alto, o famose e accanto ai binari.
    sporge = 35.0 if g in ("santuario", "abbazia", "villa") else 22.0
    return {"raggio": raggio, "quota": float(z[r - 1:r + 2, c - 1:c + 2].max()) + alto * 0.5, "resto": 200.0, "base": float(np.median(z[r - 1:r + 2, c - 1:c + 2])), "sporge": sporge,
            "vicino": 700.0 if g in ("castello", "faro", "torre", "ponte") else 500.0 if voci >= 20 else 0.0}
