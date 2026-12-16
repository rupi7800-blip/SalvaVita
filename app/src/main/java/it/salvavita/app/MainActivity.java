package it.salvavita.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.telephony.PhoneStateListener;
import android.telephony.SmsManager;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Schermata unica: un grande tasto di emergenza, colori tenui e luminosità minima.
 * Tre tocchi di fila -> conto alla rovescia breve (annullabile) -> SMS a tutti e chiamate in sequenza.
 * Finché l'app è aperta lo schermo non si spegne e non compare il blocco schermo.
 */
public class MainActivity extends Activity {

    private static final int RC_PERMESSI = 10;
    private static final long FINESTRA_TOCCHI_MS = 1500;   // massimo tempo tra un tocco e il successivo
    private static final int SECONDI_ANNULLO = 5;          // tempo per annullare un falso allarme
    private static final long IGNORA_TOCCHI_DOPO_AVVIO_MS = 1500; // tocchi extra dopo il 3° non annullano
    private static final long PAUSA_TRA_CHIAMATE_MS = 10_000;     // tempo per fermare la catena se qualcuno ha risposto
    private static final long ATTESA_AVVIO_CHIAMATA_MS = 25_000;  // se la chiamata non parte, si passa al prossimo

    private static final int COL_SFONDO = Color.parseColor("#080506");
    private static final int COL_TASTO = Color.parseColor("#4A1F22");
    private static final int COL_TASTO_ATTIVO = Color.parseColor("#6B2A2E");
    private static final int COL_TESTO = Color.parseColor("#9C6F72");
    private static final int COL_TESTO_SOBRIO = Color.parseColor("#5C4547");

    private final Handler h = new Handler(Looper.getMainLooper());
    private Button tasto;
    private TextView stato;
    private TextView avviso;

    private int tocchi = 0;
    private long ultimoTocco = 0;
    private boolean inConto = false;
    private int secondiRimasti = 0;

    // catena di chiamate
    private List<String> codaChiamate = new ArrayList<>();
    private int indiceChiamata = -1;
    private boolean inChiamata = false;
    private boolean inPausa = false;
    private long avvioConto = 0;
    private PhoneStateListener ascoltatore;

    private final Runnable prossimoDopoPausa = new Runnable() {
        @Override public void run() { inPausa = false; chiamaProssimo(); }
    };

    private final Runnable controlloAvvio = new Runnable() {
        @Override public void run() {
            if (indiceChiamata >= 0 && !inChiamata) chiamaProssimo();
        }
    };

    private final Runnable resetTocchi = new Runnable() {
        @Override public void run() { tocchi = 0; mostraRiposo(); }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            secondiRimasti--;
            if (secondiRimasti <= 0) {
                inConto = false;
                avviaEmergenza();
            } else {
                mostraConto();
                h.postDelayed(this, 1000);
            }
        }
    };

    @SuppressWarnings("deprecation")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Nessun salvaschermo, nessun blocco: lo schermo resta acceso e sopra la schermata di blocco.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        // Luminosità minima per non disturbare il sonno.
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.01f;
        getWindow().setAttributes(lp);
        getWindow().setStatusBarColor(COL_SFONDO);
        getWindow().setNavigationBarColor(COL_SFONDO);

        costruisciInterfaccia();
        richiediPermessi();
    }

    private void costruisciInterfaccia() {
        FrameLayout radice = new FrameLayout(this);
        radice.setBackgroundColor(COL_SFONDO);

        LinearLayout colonna = new LinearLayout(this);
        colonna.setOrientation(LinearLayout.VERTICAL);
        colonna.setPadding(dp(20), dp(24), dp(20), dp(24));

        avviso = new TextView(this);
        avviso.setTextColor(COL_TESTO_SOBRIO);
        avviso.setTextSize(14);
        avviso.setGravity(Gravity.CENTER);
        colonna.addView(avviso, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        tasto = new Button(this);
        tasto.setAllCaps(false);
        tasto.setTextColor(COL_TESTO);
        tasto.setTypeface(Typeface.DEFAULT_BOLD);
        tasto.setTextSize(30);
        tasto.setStateListAnimator(null);
        tasto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { alTocco(); }
        });
        LinearLayout.LayoutParams lpTasto = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        lpTasto.topMargin = dp(16);
        lpTasto.bottomMargin = dp(16);
        colonna.addView(tasto, lpTasto);

        stato = new TextView(this);
        stato.setTextColor(COL_TESTO_SOBRIO);
        stato.setTextSize(15);
        stato.setGravity(Gravity.CENTER);
        colonna.addView(stato, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        radice.addView(colonna, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Impostazioni: si apre solo con pressione lunga, per evitare tocchi accidentali.
        TextView imp = new TextView(this);
        imp.setText("Impostazioni (tieni premuto)");
        imp.setTextColor(COL_TESTO_SOBRIO);
        imp.setTextSize(12);
        imp.setPadding(dp(14), dp(14), dp(14), dp(14));
        imp.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                return true;
            }
        });
        FrameLayout.LayoutParams lpImp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        radice.addView(imp, lpImp);

        setContentView(radice);
        mostraRiposo();
    }

    private void coloraTasto(int colore) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(colore);
        g.setStroke(dp(3), Color.parseColor("#2E1315"));
        tasto.setBackground(g);
    }

    private void mostraRiposo() {
        coloraTasto(COL_TASTO);
        tasto.setText("EMERGENZA");
        int n = Prefs.numeri(this).size();
        stato.setText(n == 0
                ? "Nessun numero salvato: apri le impostazioni"
                : "Tocca 3 volte di fila per chiamare aiuto\n(" + n + (n == 1 ? " numero" : " numeri") + " di emergenza)");
    }

    private void mostraConto() {
        coloraTasto(COL_TASTO_ATTIVO);
        tasto.setText("INVIO TRA " + secondiRimasti + "\n\ntocca per annullare");
        tasto.setTextSize(22);
        stato.setText("Chiamate e SMS in partenza");
    }

    // ---- logica dei tre tocchi ----

    private void alTocco() {
        if (inConto) {
            // i tocchi in più subito dopo il terzo (panico) non devono annullare
            if (System.currentTimeMillis() - avvioConto >= IGNORA_TOCCHI_DOPO_AVVIO_MS) annulla();
            return;
        }
        if (inPausa) { fineEmergenza("Fermato"); return; }
        if (inChiamata || indiceChiamata >= 0) { return; }

        long ora = System.currentTimeMillis();
        if (ora - ultimoTocco > FINESTRA_TOCCHI_MS) tocchi = 0;
        ultimoTocco = ora;
        tocchi++;
        vibra(40);

        h.removeCallbacks(resetTocchi);
        if (tocchi >= 3) {
            tocchi = 0;
            if (Prefs.numeri(this).isEmpty()) {
                stato.setText("Prima salva almeno un numero nelle impostazioni");
                return;
            }
            inConto = true;
            avvioConto = System.currentTimeMillis();
            secondiRimasti = SECONDI_ANNULLO;
            vibra(300);
            mostraConto();
            h.postDelayed(tick, 1000);
        } else {
            coloraTasto(COL_TASTO_ATTIVO);
            stato.setText("Tocco " + tocchi + " di 3");
            h.postDelayed(resetTocchi, FINESTRA_TOCCHI_MS);
        }
    }

    private void annulla() {
        h.removeCallbacks(tick);
        inConto = false;
        tasto.setTextSize(30);
        mostraRiposo();
        stato.setText("Annullato");
        vibra(80);
    }

    // ---- emergenza: SMS + chiamate ----

    private void avviaEmergenza() {
        tasto.setTextSize(30);
        List<String> numeri = Prefs.numeri(this);
        if (numeri.isEmpty()) { mostraRiposo(); return; }

        String testo = Prefs.messaggio(this);
        String pos = posizione();
        if (pos != null) testo += " Mi trovo qui: " + pos;

        int inviati = 0;
        if (haPermesso(Manifest.permission.SEND_SMS)) {
            for (String n : numeri) {
                if (inviaSms(n, testo)) inviati++;
            }
        }
        tasto.setText("AIUTO\nIN ARRIVO");
        tasto.setTextSize(26);
        coloraTasto(COL_TASTO_ATTIVO);
        stato.setText(inviati + (inviati == 1 ? " SMS in invio" : " SMS in invio") + ", avvio le chiamate…");

        codaChiamate = new ArrayList<>(numeri);
        indiceChiamata = -1;
        ascoltaChiamate();
        chiamaProssimo();
    }

    private boolean inviaSms(String numero, String testo) {
        try {
            SmsManager sm = (Build.VERSION.SDK_INT >= 31)
                    ? getSystemService(SmsManager.class) : SmsManager.getDefault();
            ArrayList<String> parti = sm.divideMessage(testo);
            sm.sendMultipartTextMessage(numero, null, parti, null, null);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressWarnings("MissingPermission")
    private String posizione() {
        if (!haPermesso(Manifest.permission.ACCESS_FINE_LOCATION)
                && !haPermesso(Manifest.permission.ACCESS_COARSE_LOCATION)) return null;
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location migliore = null;
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (migliore == null || l.getTime() > migliore.getTime())) migliore = l;
            }
            if (migliore == null) return null;
            return "https://maps.google.com/?q=" + migliore.getLatitude() + "," + migliore.getLongitude();
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private void ascoltaChiamate() {
        if (ascoltatore != null || !haPermesso(Manifest.permission.READ_PHONE_STATE)) return;
        final TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        ascoltatore = new PhoneStateListener() {
            @Override public void onCallStateChanged(int state, String numero) {
                if (indiceChiamata < 0) return;
                if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                    h.removeCallbacks(controlloAvvio);
                    inChiamata = true;
                } else if (state == TelephonyManager.CALL_STATE_IDLE && inChiamata) {
                    inChiamata = false;
                    // Non si può sapere se l'altro ha risposto: si prosegue da soli dopo una pausa,
                    // a meno che l'utente tocchi il tasto per fermare.
                    if (indiceChiamata + 1 >= codaChiamate.size()) {
                        fineEmergenza("Chiamati tutti i numeri");
                    } else {
                        inPausa = true;
                        coloraTasto(COL_TASTO_ATTIVO);
                        tasto.setTextSize(22);
                        tasto.setText("Qualcuno ha risposto?\n\ntocca per fermare");
                        stato.setText("Altrimenti chiamo il prossimo tra 10 secondi");
                        h.postDelayed(prossimoDopoPausa, PAUSA_TRA_CHIAMATE_MS);
                    }
                }
            }
        };
        tm.listen(ascoltatore, PhoneStateListener.LISTEN_CALL_STATE);
    }

    private void chiamaProssimo() {
        indiceChiamata++;
        if (indiceChiamata >= codaChiamate.size()) {
            fineEmergenza("Chiamati tutti i numeri");
            return;
        }
        if (!haPermesso(Manifest.permission.CALL_PHONE)) {
            fineEmergenza("Permesso chiamate mancante");
            return;
        }
        String n = codaChiamate.get(indiceChiamata);
        stato.setText("Chiamo " + n + " (" + (indiceChiamata + 1) + " di " + codaChiamate.size() + ")");
        tasto.setTextSize(26);
        tasto.setText("AIUTO\nIN ARRIVO");
        try {
            startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(n))));
        } catch (Exception e) {
            chiamaProssimo();
            return;
        }
        if (ascoltatore == null) {
            // senza il permesso sullo stato del telefono non si può seguire la catena: solo il primo numero
            fineEmergenza("Chiamata avviata (consenti il permesso Telefono per chiamare anche gli altri)");
        } else {
            // se la chiamata non parte (es. scelta SIM, numero di emergenza) si passa al prossimo
            h.removeCallbacks(controlloAvvio);
            h.postDelayed(controlloAvvio, ATTESA_AVVIO_CHIAMATA_MS);
        }
    }

    @SuppressWarnings("deprecation")
    private void fineEmergenza(String msg) {
        h.removeCallbacks(prossimoDopoPausa);
        h.removeCallbacks(controlloAvvio);
        indiceChiamata = -1;
        inChiamata = false;
        inPausa = false;
        if (ascoltatore != null) {
            ((TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE))
                    .listen(ascoltatore, PhoneStateListener.LISTEN_NONE);
            ascoltatore = null;
        }
        tasto.setTextSize(30);
        mostraRiposo();
        stato.setText(msg);
    }

    // ---- permessi e utilità ----

    private void richiediPermessi() {
        List<String> mancanti = new ArrayList<>();
        String[] tutti = {Manifest.permission.SEND_SMS, Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_PHONE_STATE, Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION};
        for (String p : tutti) if (!haPermesso(p)) mancanti.add(p);
        if (!mancanti.isEmpty()) requestPermissions(mancanti.toArray(new String[0]), RC_PERMESSI);
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        super.onRequestPermissionsResult(rc, p, r);
        aggiornaAvviso();
    }

    private void aggiornaAvviso() {
        boolean ok = haPermesso(Manifest.permission.SEND_SMS) && haPermesso(Manifest.permission.CALL_PHONE)
                && haPermesso(Manifest.permission.READ_PHONE_STATE);
        avviso.setText(ok ? "" : "Mancano permessi (SMS, chiamate, telefono): consentili dalle impostazioni del telefono");
    }

    private boolean haPermesso(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onResume() {
        super.onResume();
        aggiornaAvviso();
        if (!inConto && indiceChiamata < 0) mostraRiposo();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (ascoltatore != null) {
            ((TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE))
                    .listen(ascoltatore, PhoneStateListener.LISTEN_NONE);
            ascoltatore = null;
        }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void vibra(long ms) {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v == null || !v.hasVibrator()) return;
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
