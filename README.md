# SalvaVita

App Android semplice, come il salvavita: un grande tasto di emergenza, colori tenui e luminosità minima per non disturbare il sonno.
Funziona anche **senza internet** (usa solo la rete telefonica per SMS e chiamate). Nessuna libreria esterna, APK da circa 30 KB.

## Come funziona
- **Tieni lo schermo toccato per 3 secondi**, in qualsiasi punto e con **quante dita vuoi** (anche la mano intera): conta solo che il contatto non si interrompa. Non serve mirare al tasto. Una barra in basso e un impulso di vibrazione a ogni secondo mostrano l'avanzamento, con il conto "ancora 3… 2… 1". Un tocco breve non basta; se stacchi tutto prima dei 3 secondi si riparte da capo.
- Parte un conto alla rovescia di **5 secondi**, annullabile con **5 tocchi brevi di fila** (ognuno entro 1,5 secondi dal precedente, anche con più dita). I tocchi nel primo secondo e mezzo non contano, e lo schermo mostra "Tocchi: 2 di 5". Un tocco o due non annullano. Una pressione lunga durante il conto riporta il conteggio a zero (chi preme a lungo sta chiedendo aiuto). Attenzione però: chi batte freneticamente 5 volte con tocchi brevi annulla l'allarme.
- Poi invia un **SMS a tutti** i numeri salvati (con il link alla posizione, se il telefono la conosce) e **chiama in ordine** i numeri. Un SMS che non parte viene riprovato fino a 3 volte.
- Finita una chiamata compare "Qualcuno ha risposto? tocca per fermare" (e c'è il tasto FERMA nella notifica): se non tocchi, dopo 10 secondi chiama il numero successivo. Se in quella pausa qualcuno ti richiama e rispondi, la catena si ferma da sola e non ti interrompe. Per fermare la catena servono 5 tocchi di fila sullo schermo; il tasto FERMA (o ANNULLA) della notifica invece agisce con un solo tocco. Se una chiamata non parte entro 25 secondi, passa al successivo.
- Tutto gira in un servizio in primo piano con notifica (ANNULLA / FERMA): l'emergenza prosegue anche se la schermata si chiude.
- Attenzione ai falsi allarmi: con 3 secondi di contatto continuo ovunque, un telefono tenuto in tasca o schiacciato contro il corpo con l'app aperta può partire da solo. Per questo c'è il conto alla rovescia di 5 secondi con vibrazione, e conviene tenere l'app aperta solo quando serve (es. la notte sul comodino).
- Finché l'app è aperta lo schermo **non si spegne** e **non compare il blocco schermo** né il salvaschermo.
- Numeri molto corti (112, 118...) vengono solo chiamati, senza SMS. Su molti telefoni Android li apre solo sul tastierino senza comporli: se li metti, mettili per ultimi.

## Impostazioni
Si aprono **tenendo premuto il tasto Volume + (in alto) per 3 secondi** sulla schermata principale (solo a riposo: durante un'emergenza il volume funziona normalmente). Sono raggiungibili anche dall'icona separata **"SalvaVita Impostazioni"** tra le app. Lo schermo è tutto dedicato all'emergenza: nessun punto è riservato ad altro. Lì puoi aggiungere o togliere quanti numeri vuoi, cambiare il testo dell'SMS, inviare un **SMS di prova** (non chiama nessuno), controllare i permessi e togliere il limite del risparmio batteria.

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
- 42 test automatici su motore dell'emergenza, tocco mantenuto, conteggio dei 5 tocchi e numeri (conto, annullo, SMS riprovati, chiamate che non partono, stop, tempi limite).
- Analisi statica Android (lint) senza errori, compatibilità Android 8 – 14.
- Non provata su un telefono vero: prima di fidarsene, fare l'SMS di prova e una prova completa con un numero amico.

## Note
- Per un uso davvero affidabile: disattivare l'ottimizzazione batteria per l'app e lasciare il telefono in carica di notte.
- Serve Android 8.0 o superiore.
