#!/usr/bin/env python3
"""Che cosa danno i flussi GTFS-Realtime delle città («diretta» in citta.json).

    python3 -I tools/citta/tempo_reale.py <cartella-archivi> [città…]

Per ogni flusso: quanto pesa, quante corse ha, se le corse si chiamano come nell'orario e se ci sono linea, fermata, ora e ritardo.
Serve prima di accendere la diretta in una città: senza la linea o la fermata un ritardo non si sa a chi darlo.
"""
import collections
import datetime
import json
import os
import sys
import urllib.request
import zipfile
import zlib

QUI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, QUI)
sys.path.insert(0, os.path.join(QUI, "..", "orari"))
import costruisci_citta as citta_  # noqa: E402


def campi(b):
    """I campi di un messaggio protobuf: (numero, valore), con i sottomessaggi ancora in byte."""
    i = 0
    while i < len(b):
        k = s = 0
        while True:
            c = b[i]
            i += 1
            k |= (c & 127) << s
            s += 7
            if c < 128:
                break
        tipo, n = k & 7, k >> 3
        if tipo == 0:
            v = s = 0
            while True:
                c = b[i]
                i += 1
                v |= (c & 127) << s
                s += 7
                if c < 128:
                    break
            yield n, v - (1 << 64) if v >> 63 else v
        elif tipo == 2:
            l = s = 0
            while True:
                c = b[i]
                i += 1
                l |= (c & 127) << s
                s += 7
                if c < 128:
                    break
            yield n, b[i:i + l]
            i += l
        elif tipo == 5:
            yield n, b[i:i + 4]
            i += 4
        elif tipo == 1:
            yield n, b[i:i + 8]
            i += 8
        else:
            raise ValueError(f"tipo {tipo}")


def primo(b, n, altrimenti=None):
    return next((v for k, v in campi(b) if k == n), altrimenti)


def testo(x):
    return x.decode("utf-8", "replace") if isinstance(x, bytes) else ""


def guarda(nome, url, corse, linee, fermate):
    print(f"\n== {nome} · {url}")
    try:
        r = urllib.request.Request(url, headers={"User-Agent": "MioTreno (https://github.com/fz1101hub/Mio-Treno-Binario)", "Accept-Encoding": "gzip"})
        with urllib.request.urlopen(r, timeout=60) as x:
            b = x.read(20_000_000)
            if x.headers.get("Content-Encoding") == "gzip":
                print("in viaggio", len(b), "byte")
                b = zlib.decompress(b, 31)
            print("tipo", x.headers.get("Content-Type"), "· compresso", x.headers.get("Content-Encoding"), "· ETag", bool(x.headers.get("ETag")), "· modificato", x.headers.get("Last-Modified"))
    except Exception as e:  # noqa: BLE001 - si dice e si va avanti
        print("NON RISPONDE:", type(e).__name__, str(e)[:160])
        return
    try:
        testata = primo(b, 1, b"")
        ora = primo(testata, 3)
        entita = [v for k, v in campi(b) if k == 2]
        conto, esempi, versi, ritardi = collections.Counter(), [], collections.Counter(), []
        for e in entita:
            tu, vp = primo(e, 3), primo(e, 4)
            m = tu if tu is not None else vp
            if m is None:
                conto["avvisi" if primo(e, 5) is not None else "altro"] += 1
                continue
            conto["corse" if tu is not None else "posizioni"] += 1
            viaggio = primo(m, 1, b"")
            tid, rid = testo(primo(viaggio, 1)), testo(primo(viaggio, 5))
            conto["corsa nell'orario"] += tid in corse
            conto["con linea"] += bool(rid)
            conto["linea nell'orario"] += rid in linee
            conto["stato " + str(primo(viaggio, 4, 0))] += 1
            if tu is not None:
                passaggi = [v for k, v in campi(tu) if k == 2]
                conto["ritardo della corsa"] += primo(tu, 5) is not None
                conto["passaggi"] += len(passaggi)
                versi[len(passaggi)] += 1
                for p in passaggi:
                    s = testo(primo(p, 4))
                    conto["passaggi con fermata"] += bool(s)
                    conto["fermata nell'orario"] += s in fermate
                    conto["passaggi con posto"] += primo(p, 1) is not None
                    conto["saltati"] += primo(p, 5, 0) == 1
                    ev = primo(p, 2) or primo(p, 3) or b""
                    if primo(ev, 1) is not None:
                        conto["passaggi con ritardo"] += 1
                        ritardi.append(primo(ev, 1))
                    conto["passaggi con ora"] += primo(ev, 2) is not None
                if len(esempi) < 3 and passaggi:
                    esempi.append((tid, rid, testo(primo(viaggio, 2)), testo(primo(viaggio, 3)), [(primo(p, 1), testo(primo(p, 4)), [(k, v) for k, v in campi(primo(p, 2) or primo(p, 3) or b"") if isinstance(v, int)]) for p in passaggi[:3]]))
            elif len(esempi) < 2:
                esempi.append((tid, rid, "fermata", primo(m, 3), testo(primo(m, 7)), "stato", primo(m, 4), "ora", primo(m, 5)))
        adesso = datetime.datetime.now(datetime.timezone.utc).timestamp()
        print(f"{len(b)} byte · {len(entita)} voci · di {round(adesso - ora)} secondi fa" if ora else f"{len(b)} byte · {len(entita)} voci · senza ora")
        print(dict(conto))
        print("passaggi per corsa:", versi.most_common(6))
        if ritardi:
            r = sorted(ritardi)
            print("ritardi in secondi: minimo", r[0], "metà", r[len(r) // 2], "massimo", r[-1])
        for e in esempi:
            print("  ", e)
    except Exception as e:  # noqa: BLE001 - un formato strano non ferma gli altri
        print("NON SI LEGGE:", type(e).__name__, str(e)[:160], b[:120])


def leggi(url):
    r = urllib.request.Request(url, headers={"User-Agent": "MioTreno (https://github.com/fz1101hub/Mio-Treno-Binario)"})
    with urllib.request.urlopen(r, timeout=60) as x:
        return x.read(20_000_000)


def minuti(t):
    p = t.split(":")
    return int(p[0]) * 60 + int(p[1]) if len(p) >= 2 else None


def confronta(diretta, z):
    """Dove le corse si chiamano come nell'orario ma non dicono la linea: quello che l'app ricostruisce è giusto? La linea viene dal
    flusso delle posizioni, la corsa dall'ora di partenza, la fermata dal suo numero."""
    vive, linea_di = {}, {}
    for e in (v for k, v in campi(leggi(diretta["corse"])) if k == 2):
        tu = primo(e, 3)
        v = primo(tu, 1, b"") if tu is not None else b""
        if testo(primo(v, 1)):
            vive[testo(primo(v, 1))] = (testo(primo(v, 2)), [p for k, p in campi(tu) if k == 2])
    for e in (v for k, v in campi(leggi(diretta["posizioni"])) if k == 2):
        v = primo(primo(e, 4, b""), 1, b"")
        linea_di[testo(primo(v, 1))] = testo(primo(v, 5))
    vera = {t: r for t, r in citta_.tabella(z, "trips.txt", ("trip_id", "route_id")) if t in vive}
    fermate = collections.defaultdict(list)
    for t, a, p, n in citta_.tabella(z, "stop_times.txt", ("trip_id", "arrival_time", "departure_time", "stop_sequence")):
        if t in vive:
            fermate[t].append((int(n), a or p))
    adesso = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=1)))
    ora, conto, piu, meno = adesso.hour * 60 + adesso.minute, collections.Counter(), [], []
    for t, (inizio, passaggi) in vive.items():
        l = sorted(fermate.get(t, []))
        conto["corse"] += 1
        conto["con la linea dalle posizioni"] += t in linea_di
        conto["linea giusta"] += t in linea_di and linea_di[t] == vera.get(t)
        if not l or not passaggi:
            continue
        conto["partenza uguale"] += minuti(inizio) == minuti(l[0][1])
        conto["fermate numerate da 1 di fila"] += [n for n, _ in l] == list(range(1, len(l) + 1))
        posto = primo(passaggi[0], 1, 0)
        previsto = next((minuti(x) for n, x in l if n == posto), None)
        ritardo = primo(primo(passaggi[0], 2) or primo(passaggi[0], 3) or b"", 1)
        conto["prima fermata nell'orario"] += previsto is not None
        if previsto is not None and ritardo is not None:
            piu.append(abs(previsto + ritardo / 60 - ora))
            meno.append(abs(previsto - ritardo / 60 - ora))
    print("confronto con l'orario:", dict(conto))
    if piu:
        print("la prossima fermata dista da adesso, in minuti a metà: con il ritardo sommato", round(sorted(piu)[len(piu) // 2], 1), "· tolto", round(sorted(meno)[len(meno) // 2], 1))


def main():
    archivi, solo = sys.argv[1], sys.argv[2:]
    os.makedirs(archivi, exist_ok=True)
    citta = json.load(open(os.path.join(QUI, "citta.json"), encoding="utf-8"))
    for c in citta["citta"]:
        for i, f in enumerate(c["fonti"]):
            if not f.get("diretta") or solo and c["id"] not in solo:
                continue
            chiave = f.get("id") or f"{c['id']}-{i}"
            corse, linee, fermate = set(), set(), set()
            try:
                zip_ = citta_.procura(chiave, f, archivi, False)[0]
                with zipfile.ZipFile(zip_) as z:
                    for nome, colonna, dove in (("trips.txt", "trip_id", corse), ("routes.txt", "route_id", linee), ("stops.txt", "stop_id", fermate)):
                        dove.update(r[0] for r in citta_.tabella(z, nome, (colonna,)))
                print(f"\n#### {c['nome']}: {len(corse)} corse, {len(linee)} linee, {len(fermate)} fermate nell'orario; linee {sorted(linee)[:4]}, fermate {sorted(fermate)[:4]}, corse {sorted(corse)[:3]}")
            except Exception as e:  # noqa: BLE001
                print(f"\n#### {c['nome']}: orario non letto ({type(e).__name__}: {str(e)[:160]})")
            for u in (f["diretta"]["corse"], f["diretta"].get("posizioni")):
                if u:
                    guarda(c["nome"], u, corse, linee, fermate)
            if f["diretta"].get("posizioni"):
                try:
                    with zipfile.ZipFile(zip_) as z:
                        confronta(f["diretta"], z)
                except Exception as e:  # noqa: BLE001
                    print("confronto non riuscito:", type(e).__name__, str(e)[:160])


if __name__ == "__main__":
    main()
