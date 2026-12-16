package it.salvavita.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Rect;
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
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Schermata unica: un grande tasto di emergenza, colori tenui e luminosità minima.
 * Una strisciata del dito da un lato all'altro dello schermo -> conto alla rovescia breve (annullabile)
 * -> SMS e chiamate (gestiti da EmergencyController).
 * Finché l'app è aperta lo schermo non si spegne e non compare il blocco schermo.
 */
public class MainActivity extends Activity {

    private static final int RC_PERMESSI = 10;
    private static final long IGNORA_DOPO_AVVIO_MS = 1500;    // subito dopo la strisciata non si annulla per sbaglio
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
    private TextView impostazioni;

    private View barra;                  // barra di avanzamento della strisciata
    private GestoScorrimento gesto;
    private boolean partitoDaGesto = false;
    private float progresso = 0f;
    private long ultimoTocco = 0;
    private long avvioConto = 0;
    private EmergencyEngine.Fase faseVista = EmergencyEngine.Fase.RIPOSO;

    private final EmergencyController.Ascoltatore ascolto = new EmergencyController.Ascoltatore() {
        @Override public void statoCambiato(EmergencyEngine.Stato s) { mostra(s); }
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
        // Il tasto non "scatta": tutta la schermata ascolta la strisciata (vedi onTouch sulla radice).
        tasto.setClickable(false);
        tasto.setFocusable(false);
        LinearLayout.LayoutParams lpTasto = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        lpTasto.topMargin = dp(16);
        lpTasto.bottomMargin = dp(16);
        colonna.addView(tasto, lpTasto);

        FrameLayout pista = new FrameLayout(this);
        pista.setBackgroundColor(Color.parseColor("#1A0F10"));
        barra = new View(this);
        barra.setBackgroundColor(COL_TASTO_ATTIVO);
        barra.setPivotX(0f);
        barra.setScaleX(0f);
        pista.addView(barra, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams lpPista = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8));
        lpPista.bottomMargin = dp(16);
        colonna.addView(pista, lpPista);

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
        impostazioni = imp;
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

        radice.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) { return alTocco(v, e); }
        });
        // Il gesto "Indietro" di Android parte dai bordi: lo si esclude (API 29+) e lo si ignora.
        radice.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                 int ol, int ot, int or, int ob) {
                if (Build.VERSION.SDK_INT < 29) return;
                int w = r - l, h2 = b - t;
                int mezzo = h2 / 2, meta = dp(100), largo = dp(48);
                List<Rect> zone = new ArrayList<>();
                zone.add(new Rect(0, Math.max(0, mezzo - meta), largo, Math.min(h2, mezzo + meta)));
                zone.add(new Rect(Math.max(0, w - largo), Math.max(0, mezzo - meta), w, Math.min(h2, mezzo + meta)));
                try {
                    v.setSystemGestureExclusionRects(zone);
                } catch (Exception ignorata) {
                    // facoltativo
                }
            }
        });
        setContentView(radice);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        // Un "Indietro" involontario (gesto dal bordo) non deve chiudere l'app di emergenza.
        // Per uscire si usa il tasto Home.
    }

    // ---- strisciata e tocchi ----

    private boolean alTocco(View radice, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                int larghezza = radice.getWidth() > 0 ? radice.getWidth() : getResources().getDisplayMetrics().widthPixels;
                gesto = new GestoScorrimento(larghezza, dp(12));
                gesto.inizia(e.getRawX(), e.getRawY(), e.getEventTime());
                partitoDaGesto = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (gesto == null) return true;
                float p = gesto.muovi(e.getRawX(), e.getRawY(), e.getEventTime());
                if (ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO && !partitoDaGesto) {
                    mostraProgresso(p);
                    if (gesto.completato()) {
                        partitoDaGesto = true;
                        lancia();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (gesto != null) {
                    gesto.muovi(e.getRawX(), e.getRawY(), e.getEventTime());
                    boolean tocco = gesto.eTocco();
                    boolean troppoLenta = gesto.scaduto();
                    gesto = null;
                    if (tocco) {
                        alToccoSingolo();
                    } else if (!partitoDaGesto) {
                        mostraProgresso(0f);
                        if (troppoLenta && ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO) {
                            stato.setText("Troppo lenta: striscia più decisa");
                        }
                    }
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                // un secondo dito (o il palmo): la strisciata non vale, si riparte da un nuovo tocco
                gesto = null;
                if (!partitoDaGesto) mostraProgresso(0f);
                return true;
            case MotionEvent.ACTION_CANCEL:
                gesto = null;
                if (!partitoDaGesto) mostraProgresso(0f);
                return true;
            default:
                return true;
        }
    }

    /** La strisciata è completa: parte il conto alla rovescia. */
    private void lancia() {
        ultimoTocco = System.currentTimeMillis();   // il dito che si solleva non deve annullare subito
        if (!ctrl.avvia()) {
            mostraProgresso(0f);
            stato.setText(Prefs.numeri(this).isEmpty()
                    ? "Prima salva almeno un numero nelle impostazioni"
                    : "Non riesco ad avviare, riprova");
            return;
        }
        progresso = 0f;
        barra.setScaleX(0f);
        vibra(300);
    }

    /** Un tocco semplice (senza strisciata). */
    private void alToccoSingolo() {
        long ora = System.currentTimeMillis();
        EmergencyEngine.Stato s = ctrl.stato();
        switch (s.fase) {
            case CONTO:
            case PAUSA: {
                // Si annulla/ferma solo con un tocco isolato (almeno 1 secondo dall'ultimo tocco,
                // e non subito dopo la strisciata): chi è in difficoltà batte spesso più volte.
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
                vibra(40);
                stato.setText("Non basta toccare: striscia il dito\nda un lato all'altro dello schermo");
        }
    }

    private void mostraProgresso(float p) {
        progresso = p;
        barra.setScaleX(p);
        if (ctrl.stato().fase != EmergencyEngine.Fase.RIPOSO) return;
        if (p > 0.05f) {
            coloraTasto(mescola(COL_TASTO, COL_TASTO_ATTIVO, p));
            stato.setText("Continua a strisciare…");
        } else {
            mostra(ctrl.stato());
        }
    }

    private static int mescola(int da, int a, float t) {
        float u = Math.max(0f, Math.min(1f, t));
        int r = Math.round(Color.red(da) + (Color.red(a) - Color.red(da)) * u);
        int g = Math.round(Color.green(da) + (Color.green(a) - Color.green(da)) * u);
        int b = Math.round(Color.blue(da) + (Color.blue(a) - Color.blue(da)) * u);
        return Color.rgb(r, g, b);
    }

    // ---- disegno dello stato ----

    private void mostra(EmergencyEngine.Stato s) {
        if (s.fase == EmergencyEngine.Fase.CONTO && faseVista != EmergencyEngine.Fase.CONTO) {
            avvioConto = System.currentTimeMillis();
        }
        if (s.fase != EmergencyEngine.Fase.RIPOSO) {
            progresso = 0f;
            barra.setScaleX(0f);
        }
        faseVista = s.fase;
        boolean riposo = s.fase == EmergencyEngine.Fase.RIPOSO;
        if (impostazioni != null) impostazioni.setEnabled(riposo);
        if (avviso != null) avviso.setEnabled(riposo);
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
                coloraTasto(progresso > 0.05f ? mescola(COL_TASTO, COL_TASTO_ATTIVO, progresso) : COL_TASTO);
                tasto.setTextSize(30);
                tasto.setText("EMERGENZA");
                if (progresso > 0.05f) {
                    stato.setText("Continua a strisciare…");
                } else if (s.messaggio != null) {
                    stato.setText(s.messaggio);
                } else {
                    int n = Prefs.numeri(this).size();
                    stato.setText(n == 0
                            ? "Nessun numero salvato: apri le impostazioni"
                            : "←  Striscia il dito sullo schermo  →\n(parti lontano dai bordi) per chiamare aiuto (" + n + (n == 1 ? " numero" : " numeri") + " di emergenza)");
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
