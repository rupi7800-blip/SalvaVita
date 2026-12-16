# SalvaVita

App Android semplice, come il salvavita: un grande tasto di emergenza, colori tenui e luminosità minima per non disturbare il sonno.
Funziona anche **senza internet** (usa solo la rete telefonica per SMS e chiamate). Nessuna libreria esterna, APK da circa 30 KB.

## Come funziona
- **Tieni premuto il dito** sullo schermo (ovunque, anche sul tasto) per **3 secondi**, senza staccarlo e senza spostarlo. Una barra in basso e un impulso di vibrazione a ogni secondo mostrano l'avanzamento; il telefono dice anche "ancora 3… 2… 1 secondi". Un tocco breve non basta: così non parte per sbaglio. Se sposti il dito, ne appoggi un secondo o lo stacchi prima, si riparte da capo.
- Parte un conto alla rovescia di **5 secondi**, annullabile con **un solo tocco breve e isolato** (dopo almeno 1 secondo dall'ultimo tocco e non subito dopo l'avvio). Se batti ripetutamente sullo schermo per il panico, l'allarme NON si annulla.
- Poi invia un **SMS a tutti** i numeri salvati (con il link alla posizione, se il telefono la conosce) e **chiama in ordine** i numeri. Un SMS che non parte viene riprovato fino a 3 volte.
- Finita una chiamata compare "Qualcuno ha risposto? tocca per fermare" (e c'è il tasto FERMA nella notifica): se non tocchi, dopo 10 secondi chiama il numero successivo. Se in quella pausa qualcuno ti richiama e rispondi, la catena si ferma da sola e non ti interrompe. Anche FERMA vuole un tocco isolato. Se una chiamata non parte entro 25 secondi, passa al successivo.
- Tutto gira in un servizio in primo piano con notifica (ANNULLA / FERMA): l'emergenza prosegue anche se la schermata si chiude.
- Finché l'app è aperta lo schermo **non si spegne** e **non compare il blocco schermo** né il salvaschermo.
- Numeri molto corti (112, 118...) vengono solo chiamati, senza SMS. Su molti telefoni Android li apre solo sul tastierino senza comporli: se li metti, mettili per ultimi.

## Impostazioni
In alto a destra, **tenendo premuto** su "Impostazioni": aggiungi o togli quanti numeri vuoi, cambia il testo dell'SMS, invia un **SMS di prova** (non chiama nessuno) e togli il limite del risparmio batteria.

## Installazione
1. Copia `release/SalvaVita.apk` sul telefono.
2. Aprilo e consenti "Installa da fonti sconosciute" quando richiesto.
3. Al primo avvio concedi i permessi: SMS, telefono, posizione, notifiche.
4. Dalle impostazioni invia l'SMS di prova e controlla che arrivi.

Se avevi installato la versione 1 (firmata con la chiave di prova) va **disinstallata prima**: la versione 2 usa la chiave definitiva. Da qui in avanti gli aggiornamenti si installano sopra senza perdere i numeri.

## Chiave di firma (importante)
Gli aggiornamenti si installano solo se firmati con **la stessa chiave**. La chiave **non è nel repository**.
Conserva in più posti (cloud privato, chiavetta) il file `salvavita-firma.jks` e la sua password: se si perdono, gli utenti dovranno disinstallare e reinstallare.

Per compilare con la tua chiave crea, nella cartella principale, un file `keystore.properties` (ignorato da git):
```
storeFile=/percorso/salvavita-firma.jks
storePassword=LA_TUA_PASSWORD
keyAlias=salvavita
keyPassword=LA_TUA_PASSWORD
```
Poi:
```
export ANDROID_HOME=/percorso/android-sdk
./gradlew testReleaseUnitTest lintRelease assembleRelease
```
L'APK esce in `app/build/outputs/apk/release/`. Senza `keystore.properties` la build di rilascio si blocca di proposito (per non produrre APK con la chiave sbagliata); solo per prove: `-PfirmaDiProva=true`.
Impronta SHA-256 della chiave: `49:E6:5B:42:AA:99:3D:A9:C2:24:00:DB:02:1D:32:91:26:A2:E8:11:C8:A4:B3:DA:A0:75:CF:04:3F:FB:75:97`

## Verifiche fatte
- 35 test automatici su motore dell'emergenza, riconoscimento del tocco mantenuto e numeri (conto, annullo, SMS riprovati, chiamate che non partono, stop, tempi limite).
- Analisi statica Android (lint) senza errori, compatibilità Android 8 – 14.
- Non provata su un telefono vero: prima di fidarsene, fare l'SMS di prova e una prova completa con un numero amico.

## Note
- Per un uso davvero affidabile: disattivare l'ottimizzazione batteria per l'app e lasciare il telefono in carica di notte.
- Serve Android 8.0 o superiore.
