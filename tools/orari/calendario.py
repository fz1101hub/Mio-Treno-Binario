"""I giorni di un orario che la fonte non ha ancora pubblicato, o ha pubblicato a metà: si copia un giorno uguale. Lo usano
costruisci_orari.py (le ferrovie regionali) e tools/citta/costruisci_citta.py (metro, tram e bus)."""
import datetime

FESTE = {(1, 1), (1, 6), (4, 25), (5, 1), (6, 2), (8, 15), (10, 4), (11, 1), (12, 8), (12, 25), (12, 26)}


def pasquetta(anno):
    a, b, c = anno % 19, anno // 100, anno % 100
    h = (19 * a + b - b // 4 - (b - (b + 8) // 25 + 1) // 3 + 15) % 30
    l = (32 + 2 * (b % 4) + 2 * (c // 4) - h - c % 4) % 7
    s = h + l - 7 * ((a + 11 * h + 22 * l) // 451) + 114
    return datetime.date(anno, s // 31, s % 31 + 1) + datetime.timedelta(days=1)


def tipo_giorno(d):
    if d.weekday() == 6 or (d.month, d.day) in FESTE or d == pasquetta(d.year):
        return "festivo"
    return "sabato" if d.weekday() == 5 else "feriale"


def vigilia(d):
    return (d.month, d.day) in {(12, 24), (12, 31)}


def grande(d):
    """Le feste in cui quasi tutto si ferma: mai modello di un altro giorno, e poche corse non sono un errore."""
    return (d.month, d.day) in {(12, 25), (1, 1), (5, 1), (8, 15)} or d == pasquetta(d.year) - datetime.timedelta(days=1)


def modelli_dei_giorni(corse, tutti, rifai=True):
    """Da quante corse ci sono ogni giorno in [tutti]: (posto dell'ultimo giorno pubblicato bene, {posto: posto del giorno da
    copiare}, i giorni strani). Si copiano i giorni oltre la fine e, con [rifai], quelli bucati in mezzo: molte meno corse di un
    giorno come quello, per meno di cinque giorni di fila (di più è una linea chiusa davvero). Un orario festivo o ridotto che
    la fonte dichiara (la vigilia, Santo Stefano, uno sciopero) non è un buco: vale quello."""
    specie = [tipo_giorno(d) for d in tutti]
    con = [n for n, x in enumerate(corse) if x]
    normali = {}
    for s in set(specie):
        soliti = [n for n in range(con[0], con[-1] + 1) if specie[n] == s and not grande(tutti[n]) and not vigilia(tutti[n])]
        # Una festa in mezzo alla settimana qualcuno la fa da feriale: il festivo di tutti è la domenica.
        valori = sorted(corse[n] for n in [n for n in soliti if s != "festivo" or tutti[n].weekday() == 6] or soliti)
        normali[s] = valori[len(valori) // 2] if valori else 0
    tetto, festivo = max(corse), normali.get("festivo", 0)

    def basso(n):
        solito, d = normali[specie[n]], tutti[n]
        if vigilia(d) or (d.month, d.day) in FESTE:
            return corse[n] < solito * 0.15
        if solito * 0.2 <= festivo and corse[n] >= festivo * 0.8 and corse[n]:
            return False
        return corse[n] < solito * 0.5

    # Dove comincia e finisce l'orario: un paio di corse di prova non bastano.
    veri = [n for n in range(con[0], con[-1] + 1) if corse[n] > tetto * 0.02 and not basso(n)]
    if not veri:
        return con[-1], {}, []
    da, a = veri[0], veri[-1]
    if a - da < 6:
        return a, {}, []
    bassi = [n for n in range(da, a + 1) if basso(n)] if rifai else []
    strani = []
    for n in bassi:
        i = j = n
        while i - 1 in bassi:
            i -= 1
        while j + 1 in bassi:
            j += 1
        if j - i < 4 and not grande(tutti[n]):
            strani.append(n)
    # Anche un giorno pubblicato senza corse conta: chi la domenica non gira, non gira nemmeno le prossime.
    sani = [k for k in range(da, a + 1) if k not in strani and not grande(tutti[k])]
    copie = {}
    for n in list(range(da)) + strani + list(range(a + 1, len(tutti))):
        uguali = [k for k in sani if specie[k] == specie[n]] or [k for k in veri if k in sani] or veri
        stesso = [k for k in uguali if tutti[k].weekday() == tutti[n].weekday()]
        # La vigilia non è un giorno come gli altri: si sceglie solo se non c'è altro. Poi il giorno più vicino.
        copie[n] = min(stesso or uguali, key=lambda k: (vigilia(tutti[k]), abs(k - n)))
    return a, copie, strani
