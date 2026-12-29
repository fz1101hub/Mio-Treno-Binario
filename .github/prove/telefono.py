"""Usa Mio Treno su un telefono Android virtuale come farebbe una persona, e si segna quello che non va.

Uso (workflow «Telefono virtuale»): python3 -I .github/prove/telefono.py <app.apk> <cartella-uscita> <completa|breve>
Guida lo schermo con adb e uiautomator: niente librerie di prova dentro l'app, che è quella di rilascio. Fotografa ogni passo e
alla fine scrive esito.md; esce con errore se l'app si è chiusa da sola, si è bloccata o un passo non si è potuto fare.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "it.miotreno.app"
RADICE = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def testi():
    fuori = {}
    for riga in open(os.path.join(RADICE, "shared/testi/testi.tsv"), encoding="utf-8"):
        c = riga.rstrip("\n").split("\t")
        if len(c) > 2 and not riga.startswith("#"):
            fuori[c[0]] = c[1].replace("\u00a0", " ")
    return fuori


T = testi()


def adb(*arg, attesa=60, binario=False):
    try:
        r = subprocess.run(["adb", *arg], capture_output=True, timeout=attesa)
    except subprocess.TimeoutExpired:
        return b"" if binario else ""
    return r.stdout if binario else r.stdout.decode("utf-8", "replace") + r.stderr.decode("utf-8", "replace")


def shell(comando, attesa=60):
    return adb("shell", comando, attesa=attesa)


class Problema(Exception):
    pass


class Telefono:
    def __init__(self, uscita):
        self.uscita = uscita
        self.numero = 0
        self.passi = []
        self.problemi = []

    # --- Guardare ---

    def schermo(self):
        """Gli elementi sullo schermo: (testo, descrizione, classe, centro, riquadro, acceso)."""
        for _ in range(4):
            shell("rm -f /sdcard/schermo.xml; uiautomator dump /sdcard/schermo.xml", 40)
            grezzo = shell("cat /sdcard/schermo.xml")
            inizio = grezzo.find("<?xml")
            if inizio >= 0 and "</hierarchy>" in grezzo:
                try:
                    radice = ET.fromstring(grezzo[inizio:grezzo.rindex("</hierarchy>") + 12])
                    break
                except ET.ParseError:
                    pass
            time.sleep(1.5)
        else:
            return []
        fuori = []
        for n in radice.iter("node"):
            m = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", n.get("bounds", ""))
            if not m:
                continue
            a, b, c, d = map(int, m.groups())
            fuori.append(((n.get("text") or "").replace("\u00a0", " "), (n.get("content-desc") or "").replace("\u00a0", " "), n.get("class") or "",
                          ((a + c) // 2, (b + d) // 2), (a, b, c, d), n.get("checked") == "true", n.get("package") or "", n.get("checkable") == "true"))
        return fuori

    def trova(self, cosa, secondi=12, schermo=None):
        """Il primo elemento con quel testo o quella descrizione (uguale, o che la contiene se è un'espressione regolare)."""
        fine = time.time() + secondi
        while True:
            elementi = schermo if schermo is not None else self.schermo()
            for e in elementi:
                if e[6] == "com.android.systemui":
                    continue  # l'ora in alto non è quella di un treno
                for v in e[:2]:
                    if v and (cosa.search(v) if hasattr(cosa, "search") else v == cosa):
                        if e[4][2] > e[4][0] and e[4][3] > e[4][1]:
                            return e
            if schermo is not None or time.time() > fine:
                return None
            time.sleep(0.7)

    def foto(self, nome):
        self.numero += 1
        dati = adb("exec-out", "screencap", "-p", binario=True)
        if dati[:4] == b"\x89PNG":
            open(os.path.join(self.uscita, f"{self.numero:02d}-{nome}.png"), "wb").write(dati)

    # --- Toccare ---

    def tocca(self, cosa, secondi=12, scorri=0):
        e = self.trova(cosa, secondi)
        while e is None and scorri > 0:
            self.scorri()
            scorri -= 1
            e = self.trova(cosa, 1)
        if e is None:
            visti = [v for x in self.schermo() for v in x[:2] if v]
            raise Problema(f"non trovo «{getattr(cosa, 'pattern', cosa)}»; sullo schermo: {' · '.join(dict.fromkeys(visti))[:500]}")
        shell(f"input tap {e[3][0]} {e[3][1]}")
        time.sleep(1.0)
        return e

    def scorri(self, su=True):
        l, h = self.misure()
        a, b = int(h * 0.72), int(h * 0.35)
        shell(f"input swipe {l // 2} {a if su else b} {l // 2} {b if su else a} 350")
        time.sleep(0.8)

    def misure(self):
        m = re.findall(r"(\d+)x(\d+)", shell("wm size"))
        l, h = map(int, m[-1])
        giro = re.search(r"mCurrentRotation=ROTATION_(\d+)|SurfaceOrientation: (\d)", shell("dumpsys window displays | grep -m1 mCurrentRotation"))
        if giro and (giro.group(1) in ("90", "270")):
            l, h = h, l
        return l, h

    def scrivi(self, testo):
        shell("input text '" + testo.replace(" ", "%s") + "'")
        time.sleep(1.2)

    def indietro(self):
        shell("input keyevent 4")
        time.sleep(1.0)

    # --- Stare attenti ---

    def pid(self):
        return shell(f"pidof {APP}").strip()

    def guai(self):
        """Le chiusure improvvise e i blocchi scritti nel registro da quando si è svuotato."""
        r = adb("logcat", "-d", "-b", "crash,main,system", "-v", "brief", attesa=90)
        fuori = []
        righe = r.splitlines()
        for i, l in enumerate(righe):
            if "FATAL EXCEPTION" in l or f"ANR in {APP}" in l or ("Fatal signal" in l and "miotreno" in l):
                blocco = "\n".join(x.split("): ", 1)[-1] for x in righe[i:i + 14])
                if APP in blocco or "miotreno" in blocco:
                    fuori.append(blocco)
        return fuori

    def passo(self, nome, fai):
        inizio = time.time()
        adb("logcat", "-c")
        try:
            fai()
            esito = "bene"
        except Problema as e:
            esito = str(e)
        except Exception as e:  # noqa: BLE001 - un passo che va storto non ferma gli altri
            esito = f"{type(e).__name__}: {e}"
        self.foto(re.sub(r"\W+", "-", nome.lower()).strip("-"))
        # «L'app Mio Treno continua a interrompersi»: si chiude la finestra, ma il passo non è andato.
        avviso = self.trova(re.compile(r"(si è interrotta|continua a interrompersi|non risponde|keeps stopping|has stopped|isn.t responding)"), 0, self.schermo())
        if avviso:
            esito = "Android dice: " + (avviso[0] or avviso[1])
            chiudi = self.trova(re.compile(r"^(Chiudi app|Chiudi|Close app|OK)$"), 2)
            if chiudi:
                shell(f"input tap {chiudi[3][0]} {chiudi[3][1]}")
        g = self.guai()
        if g:
            esito = "L'APP SI È CHIUSA O BLOCCATA\n" + "\n\n".join(g[:3])
        if esito != "bene":
            self.problemi.append(f"{nome}: {esito}")
        self.passi.append((nome, esito, time.time() - inizio))
        print(f"[{time.time() - inizio:5.0f} s] {nome}: {esito}", flush=True)

    def apri(self, cosa=None):
        extra = f" --es {APP}.APRI {cosa}" if cosa else ""
        # Come il tocco su una notifica: davanti alla schermata che c'è già, senza rifarla.
        shell(f"am start -W -f 0x34000000 -n {APP}/.MainActivity{extra}", 90)
        time.sleep(1.5)

    def consenti(self):
        """La domanda di Android per un permesso, se c'è."""
        e = self.trova(re.compile(r"^(Consenti|Allow|Mentre usi l.app|While using the app)$", re.I), 3)
        if e:
            shell(f"input tap {e[3][0]} {e[3][1]}")
            time.sleep(1)
        return e is not None

    def scegli_stazione(self, scritto, nome):
        campo = None
        for _ in range(8):
            campo = next((x for x in self.schermo() if x[2].endswith("EditText")), None)
            if campo:
                break
            time.sleep(1)
        if campo is None:
            raise Problema("manca il campo della stazione")
        shell(f"input tap {campo[3][0]} {campo[3][1]}")
        self.scrivi(scritto)
        # La riga sotto il campo, non quello che si è scritto.
        for _ in range(15):
            e = next((x for x in self.schermo() if x[0] == nome and not x[2].endswith("EditText") and x[4][1] > campo[4][3]), None)
            if e:
                shell(f"input tap {e[3][0]} {e[3][1]}")
                time.sleep(1.2)
                return
            time.sleep(1)
        raise Problema(f"cercando «{scritto}» non esce {nome}")


def main():
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    apk, uscita, quanto = sys.argv[1:]
    os.makedirs(uscita, exist_ok=True)
    t = Telefono(uscita)
    android = shell("getprop ro.build.version.sdk").strip()
    vivo = {}

    def installa():
        r = adb("install", "-r", apk, attesa=240)
        if "Success" not in r:
            raise Problema(r[-400:])

    def primo_avvio():
        t.apri()
        t.tocca(T["iniziamo"], 40)
        t.tocca(re.compile("^" + T["casa"] + ": "))
        t.scegli_stazione("roma ostiense", "Roma Ostiense")
        t.tocca(re.compile("^" + T["lavoro"] + ": "))
        t.scegli_stazione("roma tiburtina", "Roma Tiburtina")
        t.foto("casa-e-lavoro")
        t.tocca(T["avanti"])
        t.foto("funzioni")
        t.tocca(T["avanti"])
        t.foto("dati")
        t.tocca(T["fatto"])
        if not t.trova(T["doveAndiamo"], 15):
            raise Problema("dopo «Fatto» non si arriva a Pianifica")

    def cerca(da=("milano centrale", "Milano Centrale"), a=("roma termini", "Roma Termini")):
        t.tocca(T["schedaPianifica"], 15)
        if not t.trova(T["cercaSoluzioni"], 3):
            t.indietro()
        t.tocca(re.compile("^" + T["partenzaDa"] + "($|[ :,])"))
        t.scegli_stazione(*da)
        t.tocca(re.compile("^" + T["arrivoA"] + "($|[ :,])"))
        t.scegli_stazione(*a)
        t.tocca(T["cercaSoluzioni"])
        if not t.trova(re.compile(r"\b\d{1,2}:\d\d\b.*"), 45):
            raise Problema("nessun risultato")
        time.sleep(3)

    def dettaglio():
        # La prima soluzione cambia con l'ora: un viaggio con cambio ha un'altra pagina, senza «Segui questo viaggio».
        t.tocca(T["filtroDiretti"], 5)
        time.sleep(1)
        ora = re.compile(r"^\d{1,2}:\d\d$")
        righe = [e for e in t.schermo() if e[6] == APP and ora.match(e[0]) or re.search(r"\d{1,2}:\d\d.*\d{1,2}:\d\d", e[1])]
        if not righe:
            raise Problema("non trovo una soluzione da aprire")
        shell(f"input tap {righe[0][3][0]} {righe[0][3][1]}")
        time.sleep(3)
        if not t.trova(re.compile(re.escape(T["seguiViaggio"]) + "|" + re.escape(T["agendaMetti"])), 15):
            t.scorri()
            if not t.trova(re.compile(re.escape(T["seguiViaggio"]) + "|" + re.escape(T["agendaMetti"])), 3):
                raise Problema("nel dettaglio manca «Segui il viaggio»")

    def dal_finestrino():
        """Dal dettaglio: dove sedersi e che cosa si vede. La sera c'è «Viaggi con il buio», ma la pagina si apre lo stesso."""
        posto = re.compile("|".join(re.escape(T[k]) for k in ("siediDestra", "siediSinistra", "siediUguale", "siediBuio")))
        if not t.trova(posto, 15):
            t.scorri()
        t.tocca(posto, 5, scorri=2)
        if not t.trova(T["finestrinoTitolo"], 8):
            raise Problema("non si apre «Dal finestrino»")
        time.sleep(1)
        t.foto("dal-finestrino")
        t.indietro()

    def segui():
        t.tocca(re.compile(re.escape(T["seguiViaggio"]) + "|" + re.escape(T["agendaMetti"])), 5, scorri=3)
        t.consenti()
        time.sleep(3)

    def scheda(chiave):
        def fai():
            t.apri()
            for _ in range(4):
                e = t.trova(T[chiave], 2)
                if e:
                    break
                t.indietro()
            t.tocca(T[chiave], 5)
            time.sleep(2)
            if chiave == "schedaPartenze" and not t.trova(re.compile(r"^(?!Dati in|Tempo reale|Senza).*\b\d{1,2}:\d\d\b"), 40):
                raise Problema("in Partenze non arrivano le corse")
        return fai

    def pagina(nome, titolo):
        def fai():
            t.apri(nome)
            if not t.trova(re.compile(re.escape(titolo)), 12):
                visti = [v for x in t.schermo() for v in x[:2] if v]
                raise Problema(f"non si apre «{titolo}»; sullo schermo: {' · '.join(dict.fromkeys(visti))[:300]}")
            time.sleep(1.5)
        return fai

    def bus_e_metro():
        """Accende «Indirizzi e mezzi pubblici» e guarda le fermate vicine a Piramide, con gli orari scaricati davvero."""
        scheda("schedaPerTe")()
        t.tocca(T["schedaImpostazioni"], 3, scorri=6)
        t.tocca(T["funzioniTitolo"], 5, scorri=3)
        for _ in range(12):
            tutti = t.schermo()
            riga = t.trova(T["funzionePorta"], schermo=tutti)
            tasto = riga and next((x for x in tutti if x[7] and x[4][1] - 30 <= riga[3][1] <= x[4][3] + 30), None)
            # In fondo allo schermo il tocco può finire sulla barra: si scorre ancora un po'.
            if tasto and tasto[3][1] < t.misure()[1] * 0.8:
                break
            t.scorri()
        else:
            raise Problema("non trovo l'interruttore di «Indirizzi e mezzi pubblici»")
        shell(f"input tap {tasto[3][0]} {tasto[3][1]}")
        time.sleep(1.5)
        t.foto("funzione-accesa")
        adb("emu", "geo", "fix", "12.4823", "41.8766")
        scheda("schedaPartenze")()
        t.tocca(T["segBusMetro"], 8)
        if t.trova(T["svegliaConsenti"], 4):
            t.tocca(T["svegliaConsenti"], 2)
            t.consenti()
        for _ in range(8):
            adb("emu", "geo", "fix", "12.4823", "41.8766")
            if t.trova(re.compile("Piramide"), 6):
                break
            if t.trova(T["riprova"], 1):
                t.tocca(T["riprova"], 2)
        else:
            raise Problema("non arrivano le fermate vicine a Piramide")
        time.sleep(4)
        t.foto("fermate-vicine")
        t.tocca(re.compile("^.*Piramide"), 5)
        if not t.trova(T["partiDaQui"], 12):
            t.scorri()
            if not t.trova(T["partiDaQui"], 5):
                raise Problema("non si apre la fermata")
        time.sleep(3)

    def giornata():
        scheda("schedaPerTe")()
        t.tocca(T["gitaTitolo"], 3, scorri=6)
        primo = re.compile(re.escape(T["gitaPrimoTreno"].split("{")[0]) + r"\d")
        if not t.trova(primo, 30):
            raise Problema("nessuna meta in giornata")
        t.foto("in-giornata")
        t.tocca(primo, 5)
        if not t.trova(re.compile(r"\b\d{1,2}:\d\d\b.*"), 45):
            raise Problema("dalla meta non si arriva ai treni")
        time.sleep(3)

    def arrivo_entro():
        """«Devo essere là entro quest'ora», domani: il primo dell'elenco è l'ultimo treno comodo."""
        scheda("schedaPianifica")()
        ora = re.compile("^" + re.escape(T["campoOra"]) + "($|[ :,])")
        t.tocca(ora, 5, scorri=2)
        t.tocca(T["arrivoEntro"], 5)
        t.foto("scelta-arrivo-entro")
        t.tocca(T["ok"], 5)
        t.tocca(T["cercaSoluzioni"], 5, scorri=2)
        etichetta = re.compile("|".join(re.escape(T[k]) for k in ("entroUltimo", "entroAlLimite")))
        if not t.trova(etichetta, 60):
            visti = [v for x in t.schermo() for v in x[:2] if v]
            raise Problema("nessun treno che arriva in tempo; sullo schermo: " + " · ".join(dict.fromkeys(visti))[:300])
        t.foto("arrivo-entro")
        # Si torna a «Adesso»: le ricerche dopo sono per ora di partenza.
        t.indietro()
        t.tocca(ora, 5, scorri=2)
        t.tocca(T["adesso"], 5)

    def con_una_tappa():
        """Un viaggio che si ferma a Bologna; il primo treno va fra i preferiti, per il passo dopo."""
        scheda("schedaPianifica")()
        t.tocca(T["soloAndata"], 5, scorri=2)
        t.foto("scelta-tappa")
        t.tocca(T["conTappa"], 5)
        t.tocca(T["tappaDove"], 5)
        t.scegli_stazione("bologna centrale", "Bologna Centrale")
        t.foto("con-una-tappa")
        t.tocca(T["cercaSoluzioni"], 5, scorri=2)
        titolo = re.compile(re.escape(T["tappaTitolo"].split("{")[0]) + "Bologna")
        if not t.trova(titolo, 60):
            t.scorri()
            if not t.trova(titolo, 3):
                visti = [v for x in t.schermo() for v in x[:2] if v]
                raise Problema("nessun viaggio con la tappa a Bologna; sullo schermo: " + " · ".join(dict.fromkeys(visti))[:300])
        t.foto("risultati-tappa")
        t.tocca(re.compile("^" + re.escape(T["aggiungiSoluzionePreferiti"].split("{")[0])), 5, scorri=2)
        t.indietro()
        t.tocca(T["conTappa"], 5, scorri=2)
        t.tocca(T["soloAndata"], 5)

    def treno_di_sempre():
        scheda("schedaPerTe")()
        t.tocca(T["treniPreferiti"], 3, scorri=6)
        for _ in range(8):
            tutti = t.schermo()
            riga = t.trova(re.compile(r"^\d{1,2}:\d\d · "), schermo=tutti)
            tasto = riga and next((x for x in tutti if x[7] and x[4][1] - 30 <= riga[3][1] <= x[4][3] + 30), None)
            if tasto and tasto[3][1] < t.misure()[1] * 0.8:
                break
            t.scorri()
        else:
            raise Problema("non trovo l'interruttore del treno di sempre")
        shell(f"input tap {tasto[3][0]} {tasto[3][1]}")
        t.consenti()
        if not t.trova(T["svegliaGiorni"], 5):
            raise Problema("acceso un treno non escono i giorni")
        # Il controllo è nella sveglia di sistema, per quando parte.
        if "sempre.RicevitoreSempre" not in shell("dumpsys alarm"):
            raise Problema("la sveglia del controllo non è stata messa")

    def su_che_treno():
        """La posizione è vicino a Roma Ostiense, la stessa di «bus e metro»: a seconda dell'ora c'è un treno, più d'uno o nessuno, ma una risposta sì."""
        scheda("schedaPianifica")()
        t.tocca(T["segTreno"], 5)
        time.sleep(1.5)
        adb("emu", "geo", "fix", "12.4823", "41.8766")
        t.tocca(re.compile(re.escape(T["suCheTreno"])), 5)
        t.consenti()
        adb("emu", "geo", "fix", "12.4823", "41.8766")
        risposta = re.compile("|".join(re.escape(T[k]) for k in ("suCheTrenoQuesto", "suCheTrenoForse", "suCheTrenoUnoDi", "suCheTrenoNessuno")))
        if not t.trova(risposta, 60):
            visti = [v for x in t.schermo() for v in x[:2] if v]
            raise Problema("nessuna risposta; sullo schermo: " + " · ".join(dict.fromkeys(visti))[:300])

    def meta_strada():
        # Il passo prima è finito sui treni di una meta: un passo indietro e si è di nuovo in «Dove vado in giornata».
        t.indietro()
        if not t.trova(T["metaAggiungi"], 5):
            scheda("schedaPerTe")()
            t.tocca(T["gitaTitolo"], 3, scorri=6)
        t.tocca(T["metaAggiungi"], 15)
        t.scegli_stazione("pisa centrale", "Pisa Centrale")
        if not t.trova(re.compile(r"\d+ post[oi] per incontrarvi"), 30):
            visti = [v for x in t.schermo() for v in x[:2] if v]
            raise Problema("nessun posto a metà strada; sullo schermo: " + " · ".join(dict.fromkeys(visti))[:300])

    def stesso_treno():
        """Da Roma e da Pisa a Genova: gli Intercity della Tirrenica passano da tutte e due."""
        t.tocca(T["insiemeStesso"], 5, scorri=2)
        t.tocca(re.compile("^" + re.escape(T["insiemeDove"])), 5)
        t.scegli_stazione("genova piazza principe", "Genova Piazza Principe")
        if not t.trova(re.compile(r"\d+ treni insieme|" + re.escape(T["insiemeUnTreno"])), 30):
            visti = [v for x in t.schermo() for v in x[:2] if v]
            raise Problema("nessun treno da prendere insieme; sullo schermo: " + " · ".join(dict.fromkeys(visti))[:300])

    def sveglia():
        t.apri("sveglia")
        if not t.trova(re.compile(re.escape(T["funzioneSveglia"])), 10):
            raise Problema("non si apre la sveglia")
        def interruttore():
            return next((x for x in t.schermo() if x[7] and x[4][3] < t.misure()[1] // 2), None)
        prima = interruttore()
        if prima is None:
            raise Problema("manca l'interruttore della sveglia")
        if not prima[5]:
            shell(f"input tap {prima[3][0]} {prima[3][1]}")
            time.sleep(1)
            for _ in range(3):
                if not t.consenti():
                    break
            time.sleep(3)
            t.foto("sveglia-accesa")
            # Android può aprire la pagina «Sveglie e promemoria»: si torna indietro.
            for _ in range(2):
                if t.trova(re.compile(re.escape(T["funzioneSveglia"])), 2):
                    break
                t.indietro()
            dopo = interruttore()
            if dopo is None or not dopo[5]:
                visti = [v for x in t.schermo() for v in x[:2] if v]
                raise Problema("la sveglia non si accende; sullo schermo: " + " · ".join(dict.fromkeys(visti))[:400])
        if APP not in shell("dumpsys alarm | grep -m5 -A2 " + APP):
            raise Problema("nessuna sveglia programmata nel telefono")

    def ruota():
        shell("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
        time.sleep(4)
        t.foto("in-orizzontale")
        if not t.pid():
            raise Problema("girando il telefono l'app si chiude")
        shell("settings put system user_rotation 0")
        time.sleep(3)

    def grande():
        shell("settings put system font_scale 2.0")
        time.sleep(3)
        t.apri()
        t.foto("caratteri-doppi")
        for nome in ("sveglia", "avvisi"):
            t.apri(nome)
            t.foto("caratteri-doppi-" + nome)
        shell("settings put system font_scale 1.0")
        time.sleep(3)

    def scuro():
        shell("cmd uimode night yes")
        time.sleep(3)
        t.apri()
        t.foto("tema-scuro")
        shell("cmd uimode night no")
        time.sleep(2)

    def chiusa_dal_sistema():
        t.apri("avvisi")
        shell("input keyevent 3")
        time.sleep(2)
        prima = t.pid()
        shell(f"am kill {APP}")
        time.sleep(2)
        vivo["ucciso"] = t.pid() != prima
        t.apri()
        if not t.pid() or not t.schermo():
            raise Problema("dopo che Android l'ha chiusa non riparte")

    def senza_rete():
        shell("svc wifi disable; svc data disable; cmd connectivity airplane-mode enable")
        time.sleep(4)
        try:
            t.apri()
            for _ in range(4):
                if t.trova(T["schedaPianifica"], 2):
                    break
                t.indietro()
            # Un'altra tratta: quella di prima ce l'ha ancora in memoria.
            cerca(("bologna centrale", "Bologna Centrale"), ("verona porta nuova", "Verona Porta Nuova"))
            if not t.trova(re.compile(re.escape(T["soloOrarioAlle"].split(" · ")[0])), 5):
                raise Problema("senza rete i risultati non dicono che è solo l'orario")
        finally:
            t.foto("senza-rete")
            shell("cmd connectivity airplane-mode disable; svc wifi enable; svc data enable")
            time.sleep(5)

    def lingua():
        """Android 12 e precedenti: la lingua si sceglie dentro l'app."""
        t.apri()
        for _ in range(4):
            if t.trova(T["schedaPerTe"], 2):
                break
            t.indietro()
        t.tocca(T["schedaPerTe"])
        t.tocca(T["schedaImpostazioni"], 5, scorri=3)
        t.tocca(T["lingua"], 5, scorri=6)
        t.foto("scelta-lingua")
        t.tocca("English", 5)
        time.sleep(3)
        t.foto("in-inglese")
        if not t.trova(re.compile("^Settings$|^Language$"), 5):
            raise Problema("scelto l'inglese, l'app resta in italiano")
        t.tocca("Language", 5, scorri=6)
        t.tocca("Italiano", 5)
        time.sleep(2)

    def a_caso(quanti, seme):
        def fai():
            shell(f"monkey -p {APP} -s {seme} --throttle 60 --pct-syskeys 0 --pct-appswitch 2 --pct-anyevent 0 --ignore-security-exceptions {quanti}", 420)
            time.sleep(2)
        return fai

    t.passo("installa", installa)
    t.passo("primo avvio", primo_avvio)
    t.passo("cerca Milano Roma", cerca)
    t.passo("dettaglio", dettaglio)
    t.passo("dal finestrino", dal_finestrino)
    t.passo("segui", segui)
    t.passo("arrivo entro", arrivo_entro)
    t.passo("con una tappa", con_una_tappa)
    t.passo("il treno di sempre", treno_di_sempre)
    t.passo("su che treno sono", su_che_treno)
    t.passo("Partenze", scheda("schedaPartenze"))
    t.passo("Per te", scheda("schedaPerTe"))
    if int(android or 0) < 33:
        t.passo("lingua dentro l'app", lingua)
    t.passo("bus e metro", bus_e_metro)
    t.passo("dove vado in giornata", giornata)
    t.passo("a meta strada", meta_strada)
    t.passo("stesso treno", stesso_treno)
    t.passo("sveglia", sveglia)
    t.passo("senza rete", senza_rete)
    if quanto == "completa":
        for nome, titolo in (("allinea", "allineaTitolo"), ("agenda", "agendaTitolo"), ("cambioOrario", "cambioSchermata"), ("avvisi", "avvisiScioperi"), ("lavori", "lavoriSchermata"),
                             ("abbonamento", "abbonamentoTitolo"), ("bonus", "funzioneBonus"), ("spese730", "funzioneSpese"), ("indennizzo", "indennizzoTitolo"), ("mattino", "ilTuoMattino"),
                             ("inViaggio", "inViaggio")):
            t.passo("pagina " + nome, pagina(nome, T[titolo]))
        t.passo("gira il telefono", ruota)
        t.passo("caratteri al doppio", grande)
        t.passo("tema scuro", scuro)
        t.passo("chiusa da Android", chiusa_dal_sistema)
        for seme in (7, 21, 42):
            t.passo(f"tocchi a caso {seme}", a_caso(1500, seme))
    else:
        t.passo("tocchi a caso", a_caso(800, 5))

    memoria = re.search(r"TOTAL PSS:\s+(\d+)|TOTAL\s+(\d+)", shell(f"dumpsys meminfo {APP}"))
    with open(os.path.join(uscita, "esito.md"), "w", encoding="utf-8") as f:
        f.write(f"### Telefono virtuale, Android API {android}\n\n{len(t.passi)} passi, {len(t.problemi)} da guardare")
        f.write(f"; memoria {int(memoria.group(1) or memoria.group(2)) // 1024} MB.\n\n" if memoria else ".\n\n")
        for nome, esito, s in t.passi:
            f.write(f"- {'✅' if esito == 'bene' else '❌'} {nome} ({s:.0f} s)" + ("" if esito == "bene" else "\n\n```\n" + esito + "\n```\n") + "\n")
    if t.problemi:
        raise SystemExit(f"{len(t.problemi)} passi da guardare")


if __name__ == "__main__":
    main()
