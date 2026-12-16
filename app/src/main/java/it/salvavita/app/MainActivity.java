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
import android.os.SystemClock;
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
import java.util.List;

/**
 * Schermata unica: un grande tasto di emergenza, colori tenui e luminosità minima.
 * Dito tenuto premuto 3 secondi -> conto alla rovescia breve (annullabile)
 * -> SMS e chiamate (gestiti da EmergencyController).
 * Finché l'app è aperta lo schermo non si spegne e non compare il blocco schermo.
 */
public class MainActivity extends Activity {

    private static final int RC_PERMESSI = 10;
    private static final long IGNORA_DOPO_AVVIO_MS = 1500;    // subito dopo l'avvio non si annulla per sbaglio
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

    private View barra;                  // barra di avanzamento della pressione
    private GestoPressione gesto;
    private boolean partitoDaGesto = false;
    private int ultimoSecondo = 0;
    private float progresso = 0f;
    private long ultimoTocco = 0;
    private long avvioConto = 0;
    private EmergencyEngine.Fase faseVista = EmergencyEngine.Fase.RIPOSO;

    private final Runnable aggiornaPressione = new Runnable() {
        @Override public void run() {
            if (gesto == null || partitoDaGesto || gesto.spostato()
                    || ctrl.stato().fase != EmergencyEngine.Fase.RIPOSO) return;
            float p = gesto.progresso(SystemClock.uptimeMillis());
            mostraProgresso(p);
            int sec = (int) (p * 3f);
            if (sec > ultimoSecondo && sec < 3) {
                ultimoSecondo = sec;
                vibra(30);   // un impulso a ogni secondo, utile al buio
            }
            if (gesto.completato()) {
                partitoDaGesto = true;
                lancia();
                return;
            }
            h.postDelayed(this, 50);
        }
    };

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
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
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
        // Il tasto non "scatta": tutta la schermata e il tasto ascoltano il tocco mantenuto (vedi alTocco).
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
            @Override public boolean onTouch(View v, MotionEvent e) { return alTocco(e); }
        });
        // Anche il tasto ascolta direttamente, così il tocco arriva comunque.
        tasto.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) { return alTocco(e); }
        });
        setContentView(radice);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        // Un "Indietro" involontario non deve chiudere l'app di emergenza.
        // Per uscire si usa il tasto Home.
    }

    // ---- tocco mantenuto e tocchi ----

    private boolean alTocco(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gesto = new GestoPressione(dp(48));
                gesto.inizia(e.getRawX(), e.getRawY(), e.getEventTime());
                partitoDaGesto = false;
                ultimoSecondo = 0;
                h.removeCallbacks(aggiornaPressione);
                if (ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO) {
                    vibra(25);   // conferma che il tocco è stato sentito
                    stato.setText("Tieni premuto…");
                    h.post(aggiornaPressione);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (gesto != null && !gesto.muovi(e.getRawX(), e.getRawY())
                        && !partitoDaGesto && ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO) {
                    h.removeCallbacks(aggiornaPressione);
                    mostraProgresso(0f, false);
                    stato.setText("Hai spostato il dito: riprova e tienilo fermo");
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                // un secondo dito (o il palmo): la pressione non vale, si riparte da un nuovo tocco
                annullaPressione();
                return true;
            case MotionEvent.ACTION_UP:
                if (gesto != null) {
                    gesto.muovi(e.getRawX(), e.getRawY());
                    boolean riposo = ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO;
                    // se il dito si alza proprio ai 3 secondi, prima del prossimo passo del timer, vale lo stesso
                    gesto.progresso(e.getEventTime());
                    if (gesto.completato() && !partitoDaGesto && !gesto.spostato() && riposo) {
                        partitoDaGesto = true;
                        gesto = null;
                        h.removeCallbacks(aggiornaPressione);
                        lancia();
                        return true;
                    }
                    gesto.rilascia(e.getEventTime());
                    boolean tocco = gesto.eTocco();
                    boolean spostato = gesto.spostato();
                    boolean lanciato = partitoDaGesto;
                    annullaPressione();
                    if (tocco) {
                        alToccoSingolo();
                    } else if (!lanciato && riposo) {
                        stato.setText(spostato
                                ? "Hai spostato il dito: riprova e tienilo fermo"
                                : "Troppo breve: tieni premuto 3 secondi senza staccare");
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                annullaPressione();
                return true;
            default:
                return true;
        }
    }

    private void annullaPressione() {
        h.removeCallbacks(aggiornaPressione);
        gesto = null;
        if (!partitoDaGesto) mostraProgresso(0f, false);
    }

    /** La pressione è completa: parte il conto alla rovescia. */
    private void lancia() {
        ultimoTocco = System.currentTimeMillis();   // il dito che si solleva non deve annullare subito
        if (!ctrl.avvia()) {
            mostraProgresso(0f, false);
            stato.setText(Prefs.numeri(this).isEmpty()
                    ? "Prima salva almeno un numero nelle impostazioni"
                    : "Non riesco ad avviare, riprova");
            return;
        }
        progresso = 0f;
        barra.setScaleX(0f);
        vibra(300);
    }

    /** Un tocco breve (senza tenere premuto). */
    private void alToccoSingolo() {
        long ora = System.currentTimeMillis();
        EmergencyEngine.Stato s = ctrl.stato();
        switch (s.fase) {
            case CONTO:
            case PAUSA: {
                // Si annulla/ferma solo con un tocco breve e isolato (almeno 1 secondo dall'ultimo tocco,
                // e non subito dopo l'avvio): chi è in difficoltà batte spesso più volte.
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
                stato.setText("Non basta toccare: tieni premuto\nil dito per 3 secondi");
        }
    }

    private void mostraProgresso(float p) {
        mostraProgresso(p, true);
    }

    private void mostraProgresso(float p, boolean conTesto) {
        progresso = p;
        barra.setScaleX(p);
        if (ctrl.stato().fase != EmergencyEngine.Fase.RIPOSO) return;
        if (p > 0.02f) {
            coloraTasto(mescola(COL_TASTO, COL_TASTO_ATTIVO, p));
            if (conTesto) stato.setText(testoTieni(p));
        } else {
            coloraTasto(COL_TASTO);
            if (!conTesto) mostra(ctrl.stato());
        }
    }

    private static String testoTieni(float p) {
        int mancano = (int) Math.ceil((1f - p) * 3f - 0.001f);
        return "Tieni premuto… ancora " + Math.max(1, mancano) + (mancano <= 1 ? " secondo" : " secondi");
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
                coloraTasto(progresso > 0.02f ? mescola(COL_TASTO, COL_TASTO_ATTIVO, progresso) : COL_TASTO);
                tasto.setTextSize(30);
                tasto.setText("EMERGENZA");
                if (progresso > 0.02f) {
                    stato.setText(testoTieni(progresso));
                } else if (s.messaggio != null) {
                    stato.setText(s.messaggio);
                } else {
                    int n = Prefs.numeri(this).size();
                    stato.setText(n == 0
                            ? "Nessun numero salvato: apri le impostazioni"
                            : "Tieni premuto il dito sullo schermo\nper 3 secondi per chiamare aiuto (" + n + (n == 1 ? " numero" : " numeri") + " di emergenza)");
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
