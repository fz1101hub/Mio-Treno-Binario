"""Legge da orario.bin (formato MTO2, descritto in Orario.kt) le stazioni e le coppie di fermate una dopo l'altra, con il tempo più breve fra le due."""
import struct

VELOCI = {"FR", "FA", "FB", "ITA", "EC", "TGV", "INOUI", "OUIGO"}


def leggi(percorso):
    b = open(percorso, "rb").read()
    if b[:4] != b"MTO2":
        raise ValueError("non è un indice MTO2")
    p = 10
    n, = struct.unpack_from("<I", b, p)
    p += 4
    stringhe = []
    for _ in range(n):
        l, = struct.unpack_from("<H", b, p)
        stringhe.append(b[p + 2:p + 2 + l].decode("utf-8"))
        p += 2 + l
    n, = struct.unpack_from("<H", b, p)
    p += 2 + 17 * n
    n, = struct.unpack_from("<I", b, p)
    p += 4
    nodi = []
    for i in range(n):
        codice, nome, lat, lon, _ = struct.unpack_from("<IIiiB", b, p + 17 * i)
        nodi.append((stringhe[codice], stringhe[nome], lat / 1e6, lon / 1e6))
    p += 17 * n
    servizi, larghezza = struct.unpack_from("<IH", b, p)
    p += 6 + servizi * larghezza
    n, = struct.unpack_from("<I", b, p)
    p += 4
    corse = [struct.unpack_from("<IBBiIIIH", b, p + 24 * i) for i in range(n)]
    p += 24 * n
    n, = struct.unpack_from("<I", b, p)
    p += 4
    nodo = struct.unpack_from(f"<{n}H", b, p)
    arrivo = struct.unpack_from(f"<{n}H", b, p + 2 * n)
    partenza = struct.unpack_from(f"<{n}H", b, p + 4 * n)
    coppie, sequenze = {}, {}
    for _, _, modo, _, sigla, _, prima, quante in corse:
        if modo == 1:
            continue
        s = stringhe[sigla].split(" ")[0]
        veloce = s in VELOCI
        fermate = tuple(nodo[prima:prima + quante])
        sequenze[(fermate, veloce)] = s
        for i in range(prima, prima + quante - 1):
            a, c = nodo[i], nodo[i + 1]
            if a == c:
                continue
            chiave = (min(a, c), max(a, c), veloce)
            minuti = arrivo[i + 1] - partenza[i]
            if minuti >= 0:
                v = coppie.setdefault(chiave, [minuti, set()])
                v[0] = min(v[0], minuti)
                v[1].add(s)
    return nodi, coppie, sequenze
