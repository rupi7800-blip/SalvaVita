package it.salvavita.app;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.telecom.TelecomManager;
import android.telephony.PhoneStateListener;
import android.telephony.SmsManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Collega il motore (EmergencyEngine) al telefono: SMS, chiamate, stato delle chiamate,
 * notifica, wake lock. Vive quanto il processo, così l'emergenza prosegue anche se la schermata si chiude.
 * Tutto sul thread principale.
 */
final class EmergencyController implements EmergencyEngine.Ambiente {

    interface Ascoltatore {
        void statoCambiato(EmergencyEngine.Stato s);
    }

    static final String CANALE = "emergenza";
    static final int ID_NOTIFICA = 1;
    static final String AZ_ANNULLA = "it.salvavita.app.ANNULLA";
    static final String AZ_FERMA = "it.salvavita.app.FERMA";
    private static final String AZ_ESITO_SMS = "it.salvavita.app.ESITO_SMS";
    private static final long ATTESA_ESITO_SMS_MS = 60_000;
    private static final long WAKELOCK_MS = 20 * 60 * 1000L;

    private static EmergencyController istanza;

    static synchronized EmergencyController get(Context c) {
        if (istanza == null) istanza = new EmergencyController(c.getApplicationContext());
        return istanza;
    }

    private static final class Traccia {
        int rimaste;
        boolean errore;
        Runnable scadenza;
    }

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final EmergencyEngine motore = new EmergencyEngine(this);
    private final List<Ascoltatore> ascoltatori = new ArrayList<>();
    private final Map<String, Traccia> tracce = new HashMap<>();
    private int contatore = 0;
    private PowerManager.WakeLock wakeLock;
    private Object ascolto;                 // PhoneStateListener o TelephonyCallback
    private boolean posizioneCalcolata;
    private String posizione;

    // Sotto Android 13 il flag RECEIVER_NOT_EXPORTED non esiste: gli esiti SMS arrivano da PendingIntent esplicite del nostro pacchetto.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private EmergencyController(Context c) {
        this.ctx = c;
        try {
            IntentFilter f = new IntentFilter(AZ_ESITO_SMS);
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                    try {
                        esitoSmsRicevuto(getResultCode(), intent);
                    } catch (Exception ignorata) {
                        // mai far cadere l'app per un esito
                    }
                }
            };
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                ctx.registerReceiver(r, f);
            }
        } catch (Exception ignorata) {
            // senza esiti ci si affida al tempo massimo di attesa
        }
    }

    // ---- uso da parte della schermata ----

    EmergencyEngine.Stato stato() {
        return motore.stato();
    }

    void aggiungi(Ascoltatore a) {
        if (!ascoltatori.contains(a)) ascoltatori.add(a);
        a.statoCambiato(motore.stato());
    }

    void rimuovi(Ascoltatore a) {
        ascoltatori.remove(a);
    }

    /** Parte il conto alla rovescia. false se non ci sono numeri o è già in corso. */
    boolean avvia() {
        List<String> numeri = Prefs.numeri(ctx);
        if (numeri.isEmpty() || motore.stato().fase != EmergencyEngine.Fase.RIPOSO) return false;
        posizioneCalcolata = false;
        posizione = null;
        acquisisciWakeLock();
        avviaServizio();
        boolean seguire = haPermesso(Manifest.permission.CALL_PHONE) && registraAscolto();
        boolean ok = motore.avvia(numeri, Prefs.messaggio(ctx), seguire);
        if (!ok) {
            rimuoviAscolto();
            rilasciaWakeLock();
            fermaServizio();
        }
        return ok;
    }

    void annulla() { motore.annulla(); }

    void ferma() { motore.ferma(); }

    /** SMS di prova (solo SMS, nessuna chiamata). Restituisce quanti ne ha avviati, -1 se manca il permesso. */
    int inviaProva(List<String> numeri) {
        if (!haPermesso(Manifest.permission.SEND_SMS)) return -1;
        int n = 0;
        for (String num : numeri) {
            if (!Numeri.accettaSms(num)) continue;
            try {
                smsManager().sendTextMessage(num, null,
                        "PROVA SalvaVita: questo è solo un test, nessuna emergenza.", null, null);
                n++;
            } catch (Exception ignorata) {
                // si conta solo ciò che è partito
            }
        }
        return n;
    }

    // ---- EmergencyEngine.Ambiente ----

    @Override public void programma(Runnable r, long ritardoMs) { h.postDelayed(r, ritardoMs); }

    @Override public void annulla(Runnable r) { h.removeCallbacks(r); }

    @Override
    public void inviaSms(int sessione, String numero, String testo) {
        try {
            if (!haPermesso(Manifest.permission.SEND_SMS)) throw new SecurityException("manca SEND_SMS");
            String t = testo;
            String pos = posizione();
            if (pos != null) t += " Mi trovo qui: " + pos;
            SmsManager sm = smsManager();
            ArrayList<String> parti = sm.divideMessage(t);
            final String chiave = sessione + "|" + numero + "|" + (contatore++);
            final Traccia tr = new Traccia();
            tr.rimaste = parti.size();
            final int sess = sessione;
            final String num = numero;
            tr.scadenza = new Runnable() {
                @Override public void run() {
                    // nessun esito dal sistema: lo si considera partito, senza reinviare (niente doppioni)
                    if (tracce.remove(chiave) != null) motore.esitoSms(sess, num, true);
                }
            };
            tracce.put(chiave, tr);
            ArrayList<PendingIntent> inviati = new ArrayList<>();
            for (int i = 0; i < parti.size(); i++) {
                Intent in = new Intent(AZ_ESITO_SMS).setPackage(ctx.getPackageName())
                        .putExtra("chiave", chiave)
                        .putExtra("sessione", sessione)
                        .putExtra("numero", numero);
                inviati.add(PendingIntent.getBroadcast(ctx, contatore++, in,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            }
            h.postDelayed(tr.scadenza, ATTESA_ESITO_SMS_MS);
            sm.sendMultipartTextMessage(numero, null, parti, inviati, null);
        } catch (Exception e) {
            motore.esitoSms(sessione, numero, false);
        }
    }

    @Override
    public boolean chiama(String numero) {
        if (!haPermesso(Manifest.permission.CALL_PHONE)) return false;
        Uri uri = Uri.fromParts("tel", numero, null);
        try {
            TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
            if (tm != null) {
                tm.placeCall(uri, new Bundle());
                return true;
            }
        } catch (SecurityException ignorata) {
            // permesso revocato: si prova l'altra strada
        } catch (Exception ignorata) {
            // si prova l'altra strada
        }
        try {
            ctx.startActivity(new Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void statoCambiato(EmergencyEngine.Stato s) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                if (s.fase != EmergencyEngine.Fase.RIPOSO) nm.notify(ID_NOTIFICA, costruisciNotifica(s));
                else nm.cancel(ID_NOTIFICA);
            }
        } catch (Exception ignorata) {
            // la notifica è un di più
        }
        for (Ascoltatore a : new ArrayList<>(ascoltatori)) {
            try {
                a.statoCambiato(s);
            } catch (Exception ignorata) {
                // una schermata difettosa non deve fermare l'emergenza
            }
        }
    }

    @Override
    public void terminato(String messaggio) {
        for (Traccia t : tracce.values()) h.removeCallbacks(t.scadenza);
        tracce.clear();
        rimuoviAscolto();
        rilasciaWakeLock();
        fermaServizio();
    }

    // ---- notifica e servizio ----

    Notification notificaCorrente() {
        return costruisciNotifica(motore.stato());
    }

    private Notification costruisciNotifica(EmergencyEngine.Stato s) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CANALE) == null) {
            NotificationChannel ch = new NotificationChannel(CANALE, "Emergenza", NotificationManager.IMPORTANCE_LOW);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        String testo;
        String azione = null;
        String etichetta = null;
        switch (s.fase) {
            case CONTO:
                testo = "Invio aiuto tra " + s.secondi + " secondi";
                azione = AZ_ANNULLA;
                etichetta = "ANNULLA";
                break;
            case CHIAMATA:
                testo = s.numero.isEmpty() ? "Invio in corso" : "Chiamo " + s.numero + " (" + s.chiamataN + " di " + s.totale + ")";
                azione = AZ_FERMA;
                etichetta = "FERMA";
                break;
            case PAUSA:
                testo = "Chiamo il prossimo tra pochi secondi";
                azione = AZ_FERMA;
                etichetta = "FERMA";
                break;
            default:
                testo = "SalvaVita attivo";
        }
        Notification.Builder b = new Notification.Builder(ctx, CANALE)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("SalvaVita")
                .setContentText(testo)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        if (azione != null) {
            Intent i = new Intent(ctx, EmergencyService.class).setAction(azione);
            PendingIntent pi = PendingIntent.getService(ctx, azione.hashCode(), i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(
                    Icon.createWithResource(ctx, R.drawable.ic_stat), etichetta, pi).build());
        }
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    private void avviaServizio() {
        try {
            ctx.startForegroundService(new Intent(ctx, EmergencyService.class));
        } catch (Exception ignorata) {
            // l'emergenza prosegue comunque finché l'app è aperta
        }
    }

    private void fermaServizio() {
        try {
            ctx.stopService(new Intent(ctx, EmergencyService.class));
        } catch (Exception ignorata) {
            // niente da fare
        }
    }

    // ---- stato delle chiamate ----

    private boolean registraAscolto() {
        if (!haPermesso(Manifest.permission.READ_PHONE_STATE)) return false;
        rimuoviAscolto();
        try {
            TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) return false;
            if (Build.VERSION.SDK_INT >= 31) {
                CallbackChiamate cb = new CallbackChiamate(this);
                tm.registerTelephonyCallback(ctx.getMainExecutor(), cb);
                ascolto = cb;
            } else {
                registraVecchio(tm);
            }
            return true;
        } catch (Exception e) {
            ascolto = null;
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private void registraVecchio(TelephonyManager tm) {
        PhoneStateListener l = new PhoneStateListener() {
            @Override public void onCallStateChanged(int state, String numero) {
                statoChiamata(state);
            }
        };
        tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE);
        ascolto = l;
    }

    @SuppressWarnings("deprecation")
    private void rimuoviAscolto() {
        if (ascolto == null) return;
        try {
            TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                if (Build.VERSION.SDK_INT >= 31 && ascolto instanceof TelephonyCallback) {
                    tm.unregisterTelephonyCallback((TelephonyCallback) ascolto);
                } else if (ascolto instanceof PhoneStateListener) {
                    tm.listen((PhoneStateListener) ascolto, PhoneStateListener.LISTEN_NONE);
                }
            }
        } catch (Exception ignorata) {
            // già rimosso
        }
        ascolto = null;
    }

    void statoChiamata(int state) {
        try {
            if (state == TelephonyManager.CALL_STATE_RINGING) motore.squillo();
            else if (state == TelephonyManager.CALL_STATE_OFFHOOK) motore.chiamataIniziata();
            else if (state == TelephonyManager.CALL_STATE_IDLE) motore.chiamataTerminata();
        } catch (Exception ignorata) {
            // mai far cadere l'app
        }
    }

    @TargetApi(Build.VERSION_CODES.S)
    private static final class CallbackChiamate extends TelephonyCallback
            implements TelephonyCallback.CallStateListener {
        private final EmergencyController c;
        CallbackChiamate(EmergencyController c) { this.c = c; }
        @Override public void onCallStateChanged(int state) { c.statoChiamata(state); }
    }

    // ---- SMS ----

    private void esitoSmsRicevuto(int codice, Intent intent) {
        String chiave = intent.getStringExtra("chiave");
        Traccia t = chiave == null ? null : tracce.get(chiave);
        if (t == null) return;
        if (codice != Activity.RESULT_OK) t.errore = true;
        t.rimaste--;
        if (t.rimaste <= 0) {
            tracce.remove(chiave);
            h.removeCallbacks(t.scadenza);
            motore.esitoSms(intent.getIntExtra("sessione", -1), intent.getStringExtra("numero"), !t.errore);
        }
    }

    private SmsManager smsManager() {
        if (Build.VERSION.SDK_INT >= 31) return ctx.getSystemService(SmsManager.class);
        return smsManagerVecchio();
    }

    @SuppressWarnings("deprecation")
    private SmsManager smsManagerVecchio() {
        return SmsManager.getDefault();
    }

    // ---- varie ----

    @SuppressWarnings("MissingPermission")
    private String posizione() {
        if (posizioneCalcolata) return posizione;
        posizioneCalcolata = true;
        try {
            if (!haPermesso(Manifest.permission.ACCESS_FINE_LOCATION)
                    && !haPermesso(Manifest.permission.ACCESS_COARSE_LOCATION)) return null;
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location migliore = null;
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (migliore == null || l.getTime() > migliore.getTime())) migliore = l;
            }
            if (migliore != null) {
                posizione = "https://maps.google.com/?q=" + migliore.getLatitude() + "," + migliore.getLongitude();
            }
        } catch (Exception ignorata) {
            posizione = null;
        }
        return posizione;
    }

    private void acquisisciWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                if (pm == null) return;
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "salvavita:emergenza");
                wakeLock.setReferenceCounted(false);
            }
            wakeLock.acquire(WAKELOCK_MS);
        } catch (Exception ignorata) {
            // facoltativo
        }
    }

    private void rilasciaWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignorata) {
            // già rilasciato
        }
    }

    boolean haPermesso(String p) {
        return ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }
}
