"""Il grafo dei binari di OpenStreetMap e i percorsi dei treni fra una fermata e l'altra, senza inversioni in mezzo."""
import gzip
import json
import math

import numpy as np
from numba import njit

KM_LAT = 110.574


def xy(lon, lat):
    """Chilometri su un piano locale: per le distanze corte e gli angoli basta."""
    return lon * 111.320 * math.cos(math.radians(lat)), lat * KM_LAT


def velocita(t, veloce):
    """Chilometri all'ora con cui un treno di linea passa su un binario con queste etichette: serve a scegliere la strada, non a fare l'orario."""
    servizio, uso = t.get("service"), t.get("usage")
    if t.get("railway") == "subway":
        # Un treno non passa dalle gallerie della metropolitana, che sono sempre la strada più corta: valgono solo dove non c'è altro, sulle ferrovie
        # che OpenStreetMap segna così (Roma–Lido, Aversa–Piscinola). A Milano il treno per Garibaldi passava da Loreto, a Torino sotto la linea 1.
        return 6.0 if servizio else 12.0
    if servizio:
        return {"crossover": 45.0, "siding": 25.0, "yard": 12.0, "chiuso": 9.0, "spur": 8.0}.get(servizio, 8.0)
    if uso in ("industrial", "military", "test", "freight", "leisure"):
        return 10.0
    try:
        limite = float(str(t.get("maxspeed", "")).split(";")[0].split(" ")[0])
    except ValueError:
        limite = 0.0
    if t.get("highspeed") == "yes" or limite > 200:
        return 230.0 if veloce else 125.0
    if limite >= 30:
        base = min(limite, 200.0) * 0.85
    else:
        base = {"main": 105.0, "branch": 70.0, "tourism": 35.0}.get(uso, 45.0)
    return min(base, 160.0 if veloce else 130.0)


class Rete:
    def __init__(self, percorso):
        d = json.load(gzip.open(percorso))
        self.lon = [n[0] for n in d["nodi"]]
        self.lat = [n[1] for n in d["nodi"]]
        self.vie = d["vie"]
        # Ogni lato: da, a, indice della via.
        self.lati = [(r[i], r[i + 1], k) for k, (_, r) in enumerate(self.vie) for i in range(len(r) - 1) if r[i] != r[i + 1]]
        self.stazione_nodi = {}

    def metri(self, a, b):
        k = 111320 * math.cos(math.radians((self.lat[a] + self.lat[b]) / 2))
        return math.hypot((self.lon[a] - self.lon[b]) * k, (self.lat[a] - self.lat[b]) * 1000 * KM_LAT)

    def cuci(self, massimo=900.0):
        """Dove a un binario manca un pezzo (una stazione in rifacimento, un tratto non disegnato) unisce i due capi, se si guardano."""
        lati_di = {}
        for i, (a, b, _) in enumerate(self.lati):
            lati_di.setdefault(a, []).append(i)
            lati_di.setdefault(b, []).append(i)
        capi = []
        for n, v in lati_di.items():
            if len(v) != 1 or velocita(self.vie[self.lati[v[0]][2]][0], False) < 40:
                continue
            # Da che parte va il binario arrivando al capo: si torna indietro di una sessantina di metri.
            qui, lato, fatto = n, v[0], 0.0
            while True:
                a, b, _ = self.lati[lato]
                altro = b if a == qui else a
                fatto += self.metri(qui, altro)
                qui = altro
                dopo = [j for j in lati_di[qui] if j != lato]
                if fatto > 60 or len(dopo) != 1:
                    break
                lato = dopo[0]
            k = math.cos(math.radians(self.lat[n]))
            capi.append((n, qui, math.atan2(self.lat[n] - self.lat[qui], (self.lon[n] - self.lon[qui]) * k)))
        coppie = []
        for i, (n, _, d1) in enumerate(capi):
            k = math.cos(math.radians(self.lat[n]))
            for m, _, d2 in capi[i + 1:]:
                if abs(self.lat[n] - self.lat[m]) > 0.01 or abs(self.lon[n] - self.lon[m]) > 0.014:
                    continue
                q = self.metri(n, m)
                if not 1 < q < massimo:
                    continue
                v = math.atan2(self.lat[m] - self.lat[n], (self.lon[m] - self.lon[n]) * k)
                def scarto(a, b):
                    g = abs(a - b) % (2 * math.pi)
                    return min(g, 2 * math.pi - g)
                if scarto(v, d1) < 0.45 and scarto(v + math.pi, d2) < 0.45:
                    coppie.append((q, n, m))
        fatti, quanti = set(), 0
        self.vie.append(({"railway": "rail", "usage": "tourism", "name": "cucito"}, []))
        for q, n, m in sorted(coppie):
            if n in fatti or m in fatti:
                continue
            fatti |= {n, m}
            self.lati.append((n, m, len(self.vie) - 1))
            quanti += 1
        return quanti

    def aggancia(self, stazioni, vicino=120.0, lontano=2500.0):
        """Divide i binari nel punto più vicino a ogni stazione: [(lat, lon)] → per ogni stazione i nodi del grafo con la loro distanza."""
        la = np.array([self.lati[i][0] for i in range(len(self.lati))])
        lb = np.array([self.lati[i][1] for i in range(len(self.lati))])
        lon, lat = np.array(self.lon), np.array(self.lat)
        buono = np.array([velocita(self.vie[k][0], False) >= 25.0 or self.vie[k][0].get("railway") == "subway" and not self.vie[k][0].get("service") for _, _, k in self.lati])
        # 0 i binari normali, 1 quelli a scartamento ridotto, 2 la metropolitana: ognuno si cerca per conto suo.
        stretto = np.array([2 if t.get("railway") == "subway" else 1 if str(t.get("gauge", "1435")).split(";")[0] in ("950", "1000", "1200") or t.get("railway") == "narrow_gauge" else 0 for t, _ in self.vie])
        scarto = stretto[np.array([k for _, _, k in self.lati])]
        tagli = {}
        for s, (sla, slo) in enumerate(stazioni):
            kx = 111320 * math.cos(math.radians(sla))
            ky = 1000 * KM_LAT
            scatola = (np.abs(lon[la] - slo) < 0.04) & (np.abs(lat[la] - sla) < 0.03) & buono
            idx = np.nonzero(scatola)[0]
            if not len(idx):
                continue
            ax, ay = (lon[la[idx]] - slo) * kx, (lat[la[idx]] - sla) * ky
            bx, by = (lon[lb[idx]] - slo) * kx, (lat[lb[idx]] - sla) * ky
            dx, dy = bx - ax, by - ay
            t = np.clip(-(ax * dx + ay * dy) / np.maximum(dx * dx + dy * dy, 1e-9), 0, 1)
            d = np.hypot(ax + t * dx, ay + t * dy)
            lungo = np.hypot(dx, dy)
            presi = {}
            # Tutti i binari della stazione, uno per via; se la stazione è un punto lontano dai binari, quelli intorno al più vicino. A Nola o a Torre
            # del Greco la stazione della Circumvesuviana, a scartamento ridotto, è un'altra, e nell'orario ha lo stesso nome.
            for g in np.unique(scarto[idx]):
                suo = scarto[idx] == g
                m = d[suo].min()
                if m > (lontano if suo[d.argmin()] else 400.0 if g == 2 else 1800.0):
                    continue
                for j in np.nonzero(suo & (d <= m + vicino))[0]:
                    k = self.lati[idx[j]][2]
                    if k not in presi or d[j] < presi[k][0]:
                        # Un taglio a pochi metri da un nodo che c'è già è quel nodo.
                        dove = 0.0 if t[j] * lungo[j] < 8 else 1.0 if (1 - t[j]) * lungo[j] < 8 else float(t[j])
                        presi[k] = (float(d[j]), int(idx[j]), dove)
            for dist, lato, dove in presi.values():
                tagli.setdefault(lato, []).append((dove, s, dist))
        nuovi = []
        for lato, dove in tagli.items():
            a, b, k = self.lati[lato]
            dove.sort()
            prima = a
            for t, s, dist in dove:
                if t < 1e-6:
                    n = a
                elif t > 1 - 1e-6:
                    n = b
                else:
                    n = len(self.lon)
                    self.lon.append(self.lon[a] + (self.lon[b] - self.lon[a]) * t)
                    self.lat.append(self.lat[a] + (self.lat[b] - self.lat[a]) * t)
                self.stazione_nodi.setdefault(s, {})
                self.stazione_nodi[s][n] = min(dist, self.stazione_nodi[s].get(n, 1e9))
                if n != prima and n != b:
                    nuovi.append((prima, n, k))
                    prima = n
            self.lati[lato] = (prima, b, k)
        self.lati += nuovi

    def contrai(self, fermi=()):
        """Unisce i lati in tratti fra un bivio (o una stazione) e l'altro. Ogni tratto: nodi in ordine e, per ogni lato, la via."""
        vicini = [[] for _ in self.lon]
        for i, (a, b, _) in enumerate(self.lati):
            if a != b:
                vicini[a].append(i)
                vicini[b].append(i)
        fisso = bytearray(len(self.lon))
        for n in self.stazione_nodi.values():
            for x in n:
                fisso[x] = 1
        for x in fermi:
            fisso[x] = 1
        for i, v in enumerate(vicini):
            if v and len(v) != 2:
                fisso[i] = 1
        visti = bytearray(len(self.lati))
        self.tratti = []
        for n in range(len(self.lon)):
            if not fisso[n]:
                continue
            for i in vicini[n]:
                if visti[i]:
                    continue
                nodi, vie, qui, lato = [n], [], n, i
                while True:
                    visti[lato] = 1
                    a, b, k = self.lati[lato]
                    qui = b if a == qui else a
                    nodi.append(qui)
                    vie.append(k)
                    if fisso[qui]:
                        break
                    altri = [j for j in vicini[qui] if not visti[j]]
                    if not altri:
                        break
                    lato = altri[0]
                self.tratti.append((nodi, vie))
        return self.tratti

    def direzione(self, nodi):
        """La direzione (radianti) con cui si parte dal primo nodo, guardando una quarantina di metri avanti."""
        a, fatto, b = nodi[0], 0.0, nodi[1]
        for i in range(1, len(nodi)):
            b = nodi[i]
            fatto += self.metri(nodi[i - 1], b)
            if fatto > 40:
                break
        ax, ay = xy(self.lon[a], self.lat[a])
        bx, by = xy(self.lon[b], self.lat[a] + (self.lat[b] - self.lat[a]))
        bx = self.lon[b] * 111.320 * math.cos(math.radians(self.lat[a]))
        return math.atan2(by - ay, bx - ax)

    def prepara(self):
        """Gli array per la ricerca: ogni tratto è due stati, uno per verso."""
        n = len(self.tratti)
        self.da = np.empty(2 * n, np.int32)
        self.a = np.empty(2 * n, np.int32)
        self.dir_da = np.empty(2 * n, np.float64)
        self.dir_a = np.empty(2 * n, np.float64)
        self.lungo = np.empty(n)
        self.costo = np.empty((2, n))
        for i, (nodi, vie) in enumerate(self.tratti):
            passi = [self.metri(nodi[j], nodi[j + 1]) for j in range(len(vie))]
            self.lungo[i] = sum(passi)
            for v in (0, 1):
                self.costo[v, i] = sum(p * 3.6 / velocita(self.vie[k][0], v == 1) for p, k in zip(passi, vie))
            u = self.direzione(nodi)
            w = self.direzione(nodi[::-1])
            self.da[2 * i], self.a[2 * i], self.dir_da[2 * i], self.dir_a[2 * i] = nodi[0], nodi[-1], u, w + math.pi
            self.da[2 * i + 1], self.a[2 * i + 1], self.dir_da[2 * i + 1], self.dir_a[2 * i + 1] = nodi[-1], nodi[0], w, u + math.pi
        ordine = np.argsort(self.da, kind="stable")
        self.uscite = ordine.astype(np.int32)
        self.inizio = np.zeros(len(self.lon) + 1, np.int64)
        np.add.at(self.inizio, self.da + 1, 1)
        self.inizio = np.cumsum(self.inizio)
        self.px = np.array(self.lon)
        self.py = np.array(self.lat)
        self.usato = np.zeros(n, np.bool_)

    def percorso(self, s, t, veloce, verso=None):
        """Gli stati (tratto * 2 + verso) dalla stazione s alla t, o None. Con [verso] (radianti) si parte solo in quella direzione."""
        da, a = self.stazione_nodi.get(s), self.stazione_nodi.get(t)
        if not da or not a:
            return None
        ns, ds = np.array(list(da), np.int32), np.array([da[x] for x in da])
        nt, dt = np.array(list(a), np.int32), np.array([a[x] for x in a])
        # Un binario più lontano dal punto della stazione costa un po': fino a dieci secondi.
        r = cerca(self.inizio, self.uscite, self.a, self.dir_da, self.dir_a, self.costo[1 if veloce else 0], self.usato, self.px, self.py,
                  ns, ds * 0.08, nt, dt * 0.08, 230.0 if veloce else 130.0, 9.0 if verso is None else verso % (2 * math.pi))
        return None if len(r) == 0 else r


def angolo(a, b):
    g = abs(a - b) % (2 * math.pi)
    return min(g, 2 * math.pi - g)


@njit(cache=False)
def cerca(inizio, uscite, arriva, dir_da, dir_a, costo, usato, px, py, ns, cs, nt, ct, vmax, verso):
    quanti = len(arriva)
    migliore = np.full(quanti, np.inf)
    prima = np.full(quanti, -1, np.int32)
    chiuso = np.zeros(quanti, np.bool_)
    fine = {}
    for i in range(len(nt)):
        fine[nt[i]] = ct[i]
    tx, ty = px[nt].mean(), py[nt].mean()
    k = 111320.0 * np.cos(ty * np.pi / 180)
    def_h = 3.6 / vmax * 0.93
    import_h = 110574.0

    heap = [(0.0, np.int64(-1))]
    heap.pop()
    for i in range(len(ns)):
        for j in range(inizio[ns[i]], inizio[ns[i] + 1]):
            e = uscite[j]
            if verso < 8.0:
                g = (dir_da[e] - verso) % (2 * np.pi)
                if min(g, 2 * np.pi - g) > 0.9:
                    continue
            c = cs[i] + costo[e >> 1] * (0.93 if usato[e >> 1] else 1.0)
            if c < migliore[e]:
                migliore[e] = c
                h = np.hypot((px[arriva[e]] - tx) * k, (py[arriva[e]] - ty) * import_h) * def_h
                _push(heap, (c + h, np.int64(e)))
    meglio, ultimo = np.inf, -1
    while len(heap):
        f, e = _pop(heap)
        if f - 60.0 > meglio:
            break
        if chiuso[e]:
            continue
        chiuso[e] = True
        n = arriva[e]
        if n in fine and migliore[e] + fine[n] < meglio:
            meglio, ultimo = migliore[e] + fine[n], e
        for j in range(inizio[n], inizio[n + 1]):
            v = uscite[j]
            if v >> 1 == e >> 1 or chiuso[v]:
                continue
            g = (dir_da[v] - dir_a[e]) % (2 * np.pi)
            if g > np.pi:
                g = 2 * np.pi - g
            if g > 0.9:
                continue
            c = migliore[e] + costo[v >> 1] * (0.93 if usato[v >> 1] else 1.0) + g * 6.0
            if c < migliore[v]:
                migliore[v] = c
                prima[v] = e
                h = np.hypot((px[arriva[v]] - tx) * k, (py[arriva[v]] - ty) * import_h) * def_h
                _push(heap, (c + h, np.int64(v)))
    if ultimo < 0:
        return np.empty(0, np.int32)
    giro = [ultimo]
    while prima[giro[-1]] >= 0:
        giro.append(prima[giro[-1]])
    return np.array(giro[::-1], np.int32)


@njit
def _push(h, x):
    h.append(x)
    i = len(h) - 1
    while i > 0:
        p = (i - 1) >> 1
        if h[p][0] <= h[i][0]:
            break
        h[p], h[i] = h[i], h[p]
        i = p


@njit
def _pop(h):
    x = h[0]
    y = h.pop()
    if len(h):
        h[0] = y
        i, n = 0, len(h)
        while True:
            s = 2 * i + 1
            if s >= n:
                break
            if s + 1 < n and h[s + 1][0] < h[s][0]:
                s += 1
            if h[i][0] <= h[s][0]:
                break
            h[i], h[s] = h[s], h[i]
            i = s
    return x
