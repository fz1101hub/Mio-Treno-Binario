# Da dove vengono i dati e con quale licenza

Il codice di Mio Treno è Apache 2.0; i dati no: ognuno resta di chi lo pubblica, con la sua licenza. Questo elenco vale per
`orario.bin` (rami `dati-treni` e `ci-risultati`), per i pacchetti dei rami `dati-citta` e `orari-citta` e per l'app, che contiene il primo e scarica
gli altri quando servono. L'elenco completo, con gli
indirizzi, è in [tools/orari/pack.json](tools/orari/pack.json) e [tools/citta/citta.json](tools/citta/citta.json); nell'app è in «Fonti dei dati».

I file sono **rielaborati**: si tengono solo le corse dei prossimi giorni, si raggruppano gli orari uguali e i nomi delle fermate sono abbreviati.

## Treni (`orario.bin`)

| Fonte | Licenza |
|---|---|
| Trenitalia, Italo: National Access Point CCISS, conversione GTFS © Clément Desouche | CC BY 4.0 |
| Trenord: Regione Lombardia | CC BY 4.0 |
| Alto Adige: Open Data Hub / STA | CC0 |
| EAV: Ente Autonomo Volturno | IODL 2.0 |
| ARST, Trentino Trasporti, AMT Genova | CC BY 4.0 |
| T.F.T.: Regione Toscana | CC BY |
| Ferrovie Appulo Lucane, Ferrotramviaria, Ferrovie del Gargano, Mi.Co.Tra.: National Access Point CCISS (NeTEx) | dati aperti del punto di accesso nazionale (Reg. UE 2017/1926) |
| Trenitalia Tper: orario regionale dell'Emilia-Romagna di Trenitalia (PDF su trenitalia.com) | nessuna licenza dichiarata; si cita la fonte |
| Metromare e Roma–Viterbo: Cotral | nessuna licenza dichiarata; si cita la fonte |
| Treni della Riviera e del Fréjus: SNCF Voyageurs | **ODbL 1.0** |

La parte SNCF di `orario.bin` è una banca dati derivata sotto [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/): chi la
riusa deve citare SNCF e condividere allo stesso modo quella parte. Lo script che la ricava è
[tools/orari/costruisci_orari.py](tools/orari/costruisci_orari.py).

## Linee, gallerie e panorami (`linee.bin`)

| Fonte | Licenza |
|---|---|
| Binari, stazioni, gallerie, laghi e coste: © i contributori di [OpenStreetMap](https://www.openstreetmap.org/copyright) (estratti di Geofabrik) | **ODbL 1.0** |
| Castelli, borghi, monti e gli altri luoghi da vedere: Wikidata | CC0 |
| Forma del terreno: Copernicus GLO-90. *Produced using Copernicus WorldDEM-90 © DLR e.V. 2010-2014 and © Airbus Defence and Space GmbH 2014-2018 provided under COPERNICUS by the European Union and ESA; all rights reserved* | licenza Copernicus, uso libero citando la fonte |

`linee.bin` (ramo `ci-risultati`, cartella `linee/`) è una banca dati derivata da OpenStreetMap: vale la stessa Open Database License, e chi la riusa deve
citare OpenStreetMap e condividerla allo stesso modo. Gli script che la ricavano sono in [tools/linee](tools/linee/costruisci_linee.py). Che cosa si vede da ogni
lato lo calcolano loro sulla forma del terreno: case, alberi e barriere non ci sono.

## Metro, tram e bus (`dati-citta`)

| Fonte | Licenza |
|---|---|
| Roma: Roma Servizi per la Mobilità | CC BY 3.0 IT |
| Milano: Comune di Milano / AMAT, dati ATM | CC BY 4.0 |
| Torino: *Data source: GTT S.p.A. – Gruppo Torinese Trasporti* ([licenza](https://www.gtt.to.it/gtt_gtfs_license.html)) | uso non commerciale, citando la fonte |
| Genova, Parma, Treviso, Trento, Palermo, Messina, Lecce, Brindisi, Olbia, Toscana, ARST | CC BY 4.0 |
| Bologna e Ferrara (TPER, Marconi Express) | CC BY 3.0 IT |
| Cagliari (CTM) | CC BY 3.0 |
| Alto Adige (STA) | CC0 |
| Napoli (ANM), Venezia (ACTV), Varese (CTPI), Bari (AMTAB), Catania (AMTS e Ferrovia Circumetnea), Calabria (Regione), Biella e Vercelli (ATAP), tram di Padova (Busitalia Veneto) | pubblicati come dati aperti, senza una licenza scritta; si cita la fonte |
| Tutte le altre, con «(NAP CCISS)» accanto al nome in [citta.json](tools/citta/citta.json): Emilia, Romagna, Lombardia fuori Milano e Varese, Piemonte fuori Torino, Liguria fuori Genova, Verona, Padova, Veneto orientale, Friuli Venezia Giulia, Abruzzo, Molise, Campania fuori Napoli, Foggia, Trani, Taranto, Sassari, Nuoro, ARST: National Access Point CCISS (NeTEx) | dati aperti del punto di accesso nazionale (Reg. UE 2017/1926) |

Le Marche ci sono nel punto di accesso nazionale, ma la Regione li pubblica come «non commerciale, non opere derivate»: qui non si usano.

I ritardi in diretta (GTFS-Realtime) sono di Roma Mobilità, GTT, ACTV, TEP e Regione Toscana, con le stesse licenze degli orari: l'app li legge
direttamente e non li ripubblica. I file `.vivo` contengono solo i codici che servono per abbinarli all'orario.

Mio Treno è gratuita e senza pubblicità: chi ne ricava qualcosa di commerciale deve togliere i dati di GTT o chiedere a loro.

## Altro

- **Dal vivo**, letti dall'app e mai ripubblicati: ViaggiaTreno, lefrecce.it, Italo in Viaggio, RFI, Ministero dei Trasporti (scioperi.mit.gov.it), Open-Meteo (CC BY 4.0),
  transport.opendata.ch, SNCF e Trenitalia France (transport.data.gouv.fr).
- **Statistiche di puntualità**: raccolte dal progetto [Binario](https://github.com/fz1101hub/binario) dagli andamenti di ViaggiaTreno. Non sono ufficiali.
- **`stazioni_curato.json`**: nomi, codici e coordinate delle stazioni messi insieme per il progetto Binario da ViaggiaTreno e dagli orari pubblicati qui sopra.

Se sei il titolare di una di queste fonti e vuoi una dicitura diversa, o che non sia usata, [apri una segnalazione](https://github.com/fz1101hub/Mio-Treno-Binario/issues).
