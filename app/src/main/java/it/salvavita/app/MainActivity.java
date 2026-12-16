package it.salvavita.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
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
 * Tre tocchi di fila -> conto alla rovescia breve (annullabile) -> SMS e chiamate (gestiti da EmergencyController).
 * Finché l'app è aperta lo schermo non si spegne e non compare il blocco schermo.
 */
public class MainActivity extends Activity {

    private static final int RC_PERMESSI = 10;
    private static final long FINESTRA_TOCCHI_MS = 1500;      // massimo tempo tra un tocco e il successivo
    private static final long IGNORA_DOPO_AVVIO_MS = 1500;    // tocchi in più dopo il terzo non annullano
    private static final long TOCCO_ISOLATO_MS = 1000;        // pausa minima dall'ultimo tocco per annullare/fermare

    private static final int COL_SFONDO = Color.parseColor("#080506");
    private static final int COL_TASTO = Color.parseColor("#4A1F22");
    private static final int COL_TASTO_ATTIVO = Color.parseColor("#6B2A2E");
    private static final int COL_TESTO = Color.parseColor("#9C6F72");
    private static final int COL_TESTO_SOBRIO = Color.parseColor("#5C4547");

    private final Handler h = new Handler(Looper.getMainLooper());
    private EmergencyController ctrl;
    private Button tasto;
    private TextView stato;
    private TextView avviso;

    private int tocchi = 0;
    private long ultimoTocco = 0;
    private long avvioConto = 0;
    private EmergencyEngine.Fase faseVista = EmergencyEngine.Fase.RIPOSO;

    private final EmergencyController.Ascoltatore ascolto = new EmergencyController.Ascoltatore() {
        @Override public void statoCambiato(EmergencyEngine.Stato s) { mostra(s); }
    };

    private final Runnable resetTocchi = new Runnable() {
        @Override public void run() {
            tocchi = 0;
            mostra(ctrl.stato());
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

        ctrl = EmergencyController.get(this);
        costruisciInterfaccia();
        richiediPermessi();
    }

    private void costruisciInterfaccia() {
        FrameLayout radice = new FrameLayout(this);
        radice.setBackgroundColor(COL_SFONDO);

        LinearLayout colonna = new LinearLayout(this);
        colonna.setOrientation(LinearLayout.VERTICAL);
        colonna.setPadding(dp(20), dp(48), dp(20), dp(24));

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
        radice.addView(imp, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END));

        setContentView(radice);
    }

    // ---- tocchi ----

    private void alTocco() {
        long ora = System.currentTimeMillis();
        EmergencyEngine.Stato s = ctrl.stato();
        switch (s.fase) {
            case CONTO:
            case PAUSA: {
                // Chi è in difficoltà batte spesso più volte: si annulla/ferma solo con un tocco isolato,
                // cioè dopo almeno 1 secondo dall'ultimo tocco e dopo la finestra iniziale.
                boolean isolato = ora - ultimoTocco >= TOCCO_ISOLATO_MS;
                boolean oltreFinestra = s.fase != EmergencyEngine.Fase.CONTO || ora - avvioConto >= IGNORA_DOPO_AVVIO_MS;
                ultimoTocco = ora;
                if (isolato && oltreFinestra) {
                    if (s.fase == EmergencyEngine.Fase.CONTO) ctrl.annulla(); else ctrl.ferma();
                    vibra(80);
                }
                return;
            }
            case CHIAMATA:
                return;
            default:
                break;
        }

        if (ora - ultimoTocco > FINESTRA_TOCCHI_MS) tocchi = 0;
        ultimoTocco = ora;
        tocchi++;
        vibra(40);
        h.removeCallbacks(resetTocchi);
        if (tocchi >= 3) {
            tocchi = 0;
            if (!ctrl.avvia()) {
                stato.setText(Prefs.numeri(this).isEmpty()
                        ? "Prima salva almeno un numero nelle impostazioni"
                        : "Non riesco ad avviare, riprova");
                return;
            }
            vibra(300);
        } else {
            coloraTasto(COL_TASTO_ATTIVO);
            stato.setText("Tocco " + tocchi + " di 3");
            h.postDelayed(resetTocchi, FINESTRA_TOCCHI_MS);
        }
    }

    // ---- disegno dello stato ----

    private void mostra(EmergencyEngine.Stato s) {
        if (s.fase == EmergencyEngine.Fase.CONTO && faseVista != EmergencyEngine.Fase.CONTO) {
            avvioConto = System.currentTimeMillis();
            tocchi = 0;
            h.removeCallbacks(resetTocchi);
        }
        faseVista = s.fase;
        switch (s.fase) {
            case CONTO:
                coloraTasto(COL_TASTO_ATTIVO);
                tasto.setTextSize(22);
                tasto.setText("INVIO TRA " + s.secondi + "\n\nper annullare: un solo tocco,\ndopo una pausa");
                stato.setText("Chiamate e SMS in partenza");
                break;
            case CHIAMATA:
                coloraTasto(COL_TASTO_ATTIVO);
                tasto.setTextSize(26);
                tasto.setText("AIUTO\nIN ARRIVO");
                stato.setText(riepilogoInvio(s));
                break;
            case PAUSA:
                coloraTasto(COL_TASTO_ATTIVO);
                tasto.setTextSize(22);
                tasto.setText("Qualcuno ha risposto?\n\nper fermare: un solo tocco,\ndopo una pausa");
                stato.setText("Altrimenti chiamo il prossimo tra pochi secondi");
                break;
            default:
                coloraTasto(tocchi > 0 ? COL_TASTO_ATTIVO : COL_TASTO);
                tasto.setTextSize(30);
                tasto.setText("EMERGENZA");
                if (tocchi > 0) {
                    stato.setText("Tocco " + tocchi + " di 3");
                } else if (s.messaggio != null) {
                    stato.setText(s.messaggio);
                } else {
                    int n = Prefs.numeri(this).size();
                    stato.setText(n == 0
                            ? "Nessun numero salvato: apri le impostazioni"
                            : "Tocca 3 volte di fila per chiamare aiuto\n(" + n + (n == 1 ? " numero" : " numeri") + " di emergenza)");
                }
        }
    }

    private String riepilogoInvio(EmergencyEngine.Stato s) {
        StringBuilder sb = new StringBuilder();
        if (s.chiamataN > 0 && !s.numero.isEmpty()) {
            sb.append("Chiamo ").append(s.numero).append(" (").append(s.chiamataN).append(" di ").append(s.totale).append(")");
        } else {
            sb.append("Invio in corso");
        }
        if (s.smsTotali > 0) {
            sb.append("\nSMS inviati: ").append(s.smsOk).append(" di ").append(s.smsTotali);
            if (s.smsFalliti > 0) sb.append(" (").append(s.smsFalliti).append(" non partiti)");
        }
        if (s.messaggio != null) sb.append("\n").append(s.messaggio);
        return sb.toString();
    }

    private void coloraTasto(int colore) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(colore);
        g.setStroke(dp(3), Color.parseColor("#2E1315"));
        tasto.setBackground(g);
    }

    // ---- permessi ----

    private void richiediPermessi() {
        List<String> mancanti = new ArrayList<>();
        List<String> tutti = new ArrayList<>();
        tutti.add(Manifest.permission.SEND_SMS);
        tutti.add(Manifest.permission.CALL_PHONE);
        tutti.add(Manifest.permission.READ_PHONE_STATE);
        tutti.add(Manifest.permission.ACCESS_FINE_LOCATION);
        tutti.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33) tutti.add(Manifest.permission.POST_NOTIFICATIONS);
        for (String p : tutti) if (!haPermesso(p)) mancanti.add(p);
        if (!mancanti.isEmpty()) requestPermissions(mancanti.toArray(new String[0]), RC_PERMESSI);
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        super.onRequestPermissionsResult(rc, p, r);
        aggiornaAvviso();
    }

    private void aggiornaAvviso() {
        boolean ok = haPermesso(Manifest.permission.SEND_SMS)
                && haPermesso(Manifest.permission.CALL_PHONE)
                && haPermesso(Manifest.permission.READ_PHONE_STATE);
        if (ok) {
            avviso.setText("");
            avviso.setOnClickListener(null);
            avviso.setClickable(false);
        } else {
            avviso.setText("Mancano permessi (SMS, telefono): tocca qui per consentirli");
            avviso.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignorata) {
                        // niente da fare
                    }
                }
            });
        }
    }

    private boolean haPermesso(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    // ---- ciclo di vita ----

    @Override
    protected void onStart() {
        super.onStart();
        ctrl.aggiungi(ascolto);
    }

    @Override
    protected void onResume() {
        super.onResume();
        aggiornaAvviso();
        mostra(ctrl.stato());
    }

    @Override
    protected void onStop() {
        ctrl.rimuovi(ascolto);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void vibra(long ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignorata) {
            // la vibrazione è un di più
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
