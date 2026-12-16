# SalvaVita

App Android semplice, come il salvavita: un grande tasto di emergenza, colori tenui e luminosità minima per non disturbare il sonno.
Funziona anche **senza internet** (usa solo la rete telefonica per SMS e chiamate).

## Come funziona
- Tocca il tasto **3 volte di fila** (entro 1,5 secondi tra un tocco e l'altro).
- Parte un conto alla rovescia di **5 secondi**, annullabile toccando di nuovo il tasto (evita i falsi allarmi).
- Poi invia un **SMS a tutti** i numeri salvati (con il link alla posizione, se il telefono la conosce) e **chiama in ordine** i numeri.
  Finita una chiamata compare "Qualcuno ha risposto? tocca per fermare": se non tocchi, dopo 10 secondi chiama il numero successivo.
  Se una chiamata non parte entro 25 secondi, passa al successivo.
- Dopo il terzo tocco, i tocchi in più nel primo secondo e mezzo vengono ignorati (non annullano per sbaglio).
- Finché l'app è aperta lo schermo **non si spegne** e **non compare il blocco schermo** né il salvaschermo.

## Impostazioni
In alto a destra, **tenendo premuto** su "Impostazioni": aggiungi o togli quanti numeri vuoi e cambia il testo dell'SMS.

## Installazione
1. Copia `release/SalvaVita.apk` sul telefono.
2. Aprilo e consenti "Installa da fonti sconosciute" quando richiesto.
3. Al primo avvio concedi i permessi: SMS, telefono, posizione.

## Compilare da zero
```
export ANDROID_HOME=/percorso/android-sdk
./gradlew assembleRelease
```
L'APK esce in `app/build/outputs/apk/release/`. Serve Android 8.0 o superiore.

## Note
- Per un uso davvero affidabile conviene disattivare l'ottimizzazione batteria per l'app e lasciare il telefono in carica di notte.
- L'APK è firmato con una chiave di prova: per aggiornare un telefono su cui è già installata bisogna usare la stessa chiave, altrimenti si disinstalla e si reinstalla.
