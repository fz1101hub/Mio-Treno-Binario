"""Controlla i flussi GTFS-Realtime che il telefono legge per i treni francesi, e ne scrive un riassunto.

Usato da aggiorna_orari.py (workflow «Orari ufficiali»). Non serve all'app: dice quanto pesano, quanti treni hanno e come
sono scritti (un esempio per flusso), così se la fonte cambia formato lo si vede nel rapporto della settimana. Legge il
protobuf con la sola libreria standard: numeri di campo e tipi di gtfs-realtime.proto. «campione»: gli orari programmati
(senza il ritardo) dei treni cercati, da confrontare con l'indice: il telefono riconosce le fermate da quelli.
"""

import gzip
import io
import re
import urllib.request

MASSIMO_BYTE = 40 * 1024 * 1024


def campi(dati):
    """I campi di un messaggio protobuf: (numero, valore); valore è un intero o i byte del campo."""
    i, fine = 0, len(dati)

    def varint(i):
        x = s = 0
        while True:
            b = dati[i]
            i += 1
            x |= (b & 0x7F) << s
            if b < 0x80:
                return x, i
            s += 7
            if s > 63:
                raise ValueError("varint troppo lungo")

    while i < fine:
        chiave, i = varint(i)
        numero, tipo = chiave >> 3, chiave & 7
        if tipo == 0:
            valore, i = varint(i)
        elif tipo == 2:
            quanti, i = varint(i)
            if i + quanti > fine:
                raise ValueError("campo oltre la fine")
            valore, i = dati[i:i + quanti], i + quanti
        elif tipo in (1, 5):
            quanti = 8 if tipo == 1 else 4
            valore, i = int.from_bytes(dati[i:i + quanti], "little"), i + quanti
        else:
            raise ValueError(f"tipo {tipo}")
        yield numero, valore


def segno(x):
    """Gli int32 e int64 negativi arrivano come interi a 64 bit senza segno."""
    return x - (1 << 64) if x >= 1 << 63 else x


def testo(b):
    return re.sub(r"[^\w .,:;/()\[\]'’«»+%&?!-]", " ", b.decode("utf-8", "replace"))[:300]


def orario(b):
    d = dict(campi(b))
    return {k: segno(d[n]) for n, k in ((1, "delay"), (2, "time")) if n in d}


def corsa(b):
    d = dict(campi(b))
    return {k: (testo(d[n]) if isinstance(d[n], bytes) else d[n]) for n, k in
            ((1, "trip_id"), (2, "start_time"), (3, "start_date"), (4, "schedule_relationship"), (5, "route_id")) if n in d}


def aggiornamento(b):
    trip, fermate = {}, []
    for n, v in campi(b):
        if n == 1:
            trip = corsa(v)
        elif n == 2:
            f = {}
            for m, x in campi(v):
                if m == 1:
                    f["stop_sequence"] = x
                elif m == 2:
                    f["arrival"] = orario(x)
                elif m == 3:
                    f["departure"] = orario(x)
                elif m == 4:
                    f["stop_id"] = testo(x)
                elif m == 5:
                    f["schedule_relationship"] = x
            fermate.append(f)
    return {"trip": trip, "stop_time_update": fermate}


def tradotto(b):
    return [{("language" if m == 2 else "text"): testo(x) for m, x in campi(v) if m in (1, 2)} for n, v in campi(b) if n == 1]


def avviso(b):
    corse, a = [], {}
    for n, v in campi(b):
        if n == 5:
            for m, x in campi(v):
                if m == 4:
                    corse.append(corsa(x))
        elif n in (6, 7):
            a["cause" if n == 6 else "effect"] = v
        elif n in (10, 11):
            a["header" if n == 10 else "description"] = tradotto(v)
    return {"corse": corse[:3], "quante": len(corse), **a}


def campione(a):
    """[treno, data, orari programmati in secondi, ritardi in secondi] di un aggiornamento."""
    orari, ritardi = [], []
    for f in a["stop_time_update"]:
        e = f.get("departure") or f.get("arrival") or {}
        if "time" in e:
            orari.append(e["time"] - e.get("delay", 0))
            ritardi.append(e.get("delay", 0))
    return [a["trip"].get("trip_id", "")[:18], a["trip"].get("start_date"), orari, ritardi]


def riassunto(url, agente, cerca):
    richiesta = urllib.request.Request(url, headers={"User-Agent": agente, "Accept-Encoding": "gzip"})
    with urllib.request.urlopen(richiesta, timeout=60) as r:
        rete = r.read(MASSIMO_BYTE + 1)
        compresso = r.headers.get("Content-Encoding") == "gzip"
    if len(rete) > MASSIMO_BYTE:
        raise ValueError("troppo grande")
    dati = gzip.GzipFile(fileobj=io.BytesIO(rete)).read(4 * MASSIMO_BYTE) if compresso else rete
    esito = {"byteInRete": len(rete), "byte": len(dati), "corse": 0, "avvisi": 0, "esempi": [], "campione": [], "imprese": {}}
    primi, scelti = [], []
    for n, v in campi(dati):
        if n == 1:
            esito["intestazione"] = {m: (testo(x) if isinstance(x, bytes) else x) for m, x in campi(v)}
        if n != 2:
            continue
        for m, x in campi(v):
            if m == 3:
                esito["corse"] += 1
                cercata = re.search(cerca.encode(), x)
                impresa = re.search(rb"OCE[A-Z]{2}(?=\d)", x)  # OCESN SNCF Voyageurs, OCESA Sud Azur (Nizza-Ventimiglia)…
                if impresa:
                    sigla = impresa.group(0).decode()
                    esito["imprese"][sigla] = esito["imprese"].get(sigla, 0) + 1
                elenco = scelti if cercata else primi
                if cercata and len(esito["campione"]) < 60:
                    esito["campione"].append(campione(aggiornamento(x)))
                if len(elenco) < 2:
                    elenco.append(aggiornamento(x))
            elif m == 5:
                esito["avvisi"] += 1
                elenco = scelti if re.search(cerca.encode(), x) else primi
                if len(elenco) < 3:
                    elenco.append(avviso(x))
    esito["esempi"] = (scelti + primi)[:4]
    return esito


def scarica(url, agente):
    """(testo, byte in rete) di una pagina."""
    richiesta = urllib.request.Request(url, headers={"User-Agent": agente, "Accept-Encoding": "gzip"})
    with urllib.request.urlopen(richiesta, timeout=60) as r:
        rete = r.read(MASSIMO_BYTE)
        dati = gzip.GzipFile(fileobj=io.BytesIO(rete)).read(4 * MASSIMO_BYTE) if r.headers.get("Content-Encoding") == "gzip" else rete
    return dati.decode("utf-8", "replace"), len(rete)


def monitor(base, stazioni, agente):
    """Il monitor di RFI nelle stazioni da cui partono i treni francesi: il numero della stazione, il peso e le righe.

    Il telefono ne legge binario e ritardo; i numeri delle stazioni stanno scritti nell'app per non scaricare l'elenco.
    """
    elenco, peso = scarica(base + "/Home", agente)
    numeri = {re.sub(r"\s+", " ", n).strip().upper(): int(v) for v, n in re.findall(r'<option[^>]*value="(\d+)"[^>]*>([^<]+)</option>', elenco)}
    esito = {"elenco": {"stazioni": len(numeri), "byteInRete": peso, "byte": len(elenco)}}
    for nome in stazioni:
        if nome not in numeri:
            esito[nome] = {"errore": "non c'è", "simili": [n for n in numeri if n.startswith(nome.split()[0])][:5]}
            continue
        esito[nome] = {"numero": numeri[nome]}
        for verso, arrivi in (("partenze", "False"), ("arrivi", "True")):
            pagina, peso = scarica(f"{base}/Monitor?placeId={numeri[nome]}&arrivals={arrivi}", agente)
            righe = []
            for r in re.findall(r'<tr[^>]*name="treno"[^>]*>([\s\S]*?)</tr>', pagina):
                def cella(id_):
                    c = re.search(r'<td[^>]*id="' + id_ + r'"([^>]*)>([\s\S]*?)</td>', r)
                    return testo(re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", c.group(2))).strip().encode()) if c else None
                impresa = re.search(r'alt="([^"]+)"[^>]*class="logoCliente"', r)
                categoria = re.search(r'alt="Categoria ([^"]+)"', r)
                righe.append([testo(impresa.group(1).encode()) if impresa else "?", testo(categoria.group(1).encode()) if categoria else "?"]
                             + [cella(c) for c in ("RTreno", "RStazione", "ROrario", "RRitardo", "RBinario")])
            esito[nome][verso] = {"byteInRete": peso, "byte": len(pagina), "righe": righe[:25]}
    return esito
