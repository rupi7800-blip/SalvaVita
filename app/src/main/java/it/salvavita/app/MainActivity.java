package it.salvavita.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.KeyEvent;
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

    private View barra;                  // barra di avanzamento della pressione
    private GestoPressione gesto;
    private boolean partitoDaGesto = false;
    private int ultimoSecondo = 0;
    private float progresso = 0f;
    private final ContaTocchi conta = new ContaTocchi();
    private long avvioConto = 0;
    private EmergencyEngine.Fase faseVista = EmergencyEngine.Fase.RIPOSO;

    private final Runnable aggiornaPressione = new Runnable() {
        @Override public void run() {
            if (gesto == null || partitoDaGesto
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

    private boolean volumeGiu = false;
    private final Runnable apriImpostazioni = new Runnable() {
        @Override public void run() {
            boolean ancoraGiu = volumeGiu;
            volumeGiu = false;
            // solo a riposo: durante un'emergenza non si apre nulla
            if (!ancoraGiu || ctrl.stato().fase != EmergencyEngine.Fase.RIPOSO) return;
            vibra(200);
            try {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            } catch (Exception ignorata) {
                // niente da fare
            }
        }
    };

    private final Runnable resetConta = new Runnable() {
        @Override public void run() {
            conta.azzera();
            mostra(ctrl.stato());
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
        // Nessuna vista si prende i tocchi: li legge tutti l'activity (vedi dispatchTouchEvent),
        // con qualsiasi numero di dita e in qualsiasi punto dello schermo.
        tasto.setClickable(false);
        tasto.setFocusable(false);
        tasto.setEnabled(false);
        tasto.setTextColor(COL_TESTO);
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

        setContentView(radice);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        // Un "Indietro" involontario non deve chiudere l'app di emergenza.
        // Per uscire si usa il tasto Home.
    }

    // ---- tocco mantenuto e tocchi ----

    /** Volume + tenuto 3 secondi (solo a riposo): apre le impostazioni. Altrimenti il tasto funziona normalmente. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.KEYCODE_VOLUME_UP) return super.dispatchKeyEvent(e);
        boolean riposo = ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (volumeGiu) return true;                              // ripetizioni del tasto tenuto
            if (!riposo || e.getRepeatCount() > 0) return super.dispatchKeyEvent(e);   // in emergenza: volume normale
            volumeGiu = true;
            h.removeCallbacks(apriImpostazioni);
            h.postDelayed(apriImpostazioni, GestoPressione.DURATA_MS);
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            boolean eraNostro = volumeGiu;
            volumeGiu = false;
            h.removeCallbacks(apriImpostazioni);
            if (!eraNostro) return super.dispatchKeyEvent(e);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onWindowFocusChanged(boolean conFocus) {
        super.onWindowFocusChanged(conFocus);
        if (!conFocus) {
            // tendina delle notifiche, pannello del volume...: il rilascio del tasto o del dito andrebbe altrove
            volumeGiu = false;
            h.removeCallbacks(apriImpostazioni);
            h.removeCallbacks(aggiornaPressione);
            gesto = null;
        }
    }

    /** Tutti i tocchi della finestra passano da qui, prima di qualunque vista. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        try {
            return alTocco(e);
        } catch (RuntimeException errore) {
            return true;   // un tocco sbagliato non deve mai far cadere l'app
        }
    }

    private boolean alTocco(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // il primo dito si appoggia: inizia il contatto (gli altri dita si aggiungono senza effetto)
                gesto = new GestoPressione();
                gesto.inizia(e.getEventTime());
                partitoDaGesto = false;
                ultimoSecondo = 0;
                h.removeCallbacks(aggiornaPressione);
                if (ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO) {
                    vibra(25);   // conferma che il tocco è stato sentito
                    stato.setText("Tieni premuto…");
                    h.post(aggiornaPressione);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (gesto != null) {
                    boolean riposo = ctrl.stato().fase == EmergencyEngine.Fase.RIPOSO;
                    // se l'ultimo dito si alza proprio ai 3 secondi, prima del prossimo passo del timer, vale lo stesso
                    gesto.progresso(e.getEventTime());
                    if (gesto.completato() && !partitoDaGesto && riposo) {
                        partitoDaGesto = true;
                        gesto = null;
                        h.removeCallbacks(aggiornaPressione);
                        lancia();
                        return true;
                    }
                    gesto.rilascia(e.getEventTime());
                    boolean tocco = gesto.eTocco();
                    boolean lanciato = partitoDaGesto;
                    // chi preme a lungo durante conto/pausa sta chiedendo aiuto: il conteggio dei 5 tocchi riparte
                    if (!riposo && !tocco) {
                        conta.azzera();
                        h.removeCallbacks(resetConta);
                    }
                    annullaPressione();
                    if (!riposo && !tocco) mostra(ctrl.stato());
                    if (tocco) {
                        alToccoSingolo();
                    } else if (!lanciato && riposo) {
                        stato.setText("Troppo breve: tieni lo schermo toccato\nper 3 secondi senza staccare");
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                // il telefono ha annullato il contatto (es. palmo respinto): si riparte al tocco successivo
                annullaPressione();
                return true;
            default:
                // altre dita che si appoggiano o si alzano, movimenti: non cambiano nulla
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
        conta.azzera();
        if (!ctrl.avvia()) {
            mostraProgresso(0f, false);
            stato.setText(Prefs.numeri(this).isEmpty()
                    ? "Prima salva almeno un numero: tieni premuto\nVolume + per 3 secondi (Impostazioni)"
                    : "Non riesco ad avviare, riprova");
            return;
        }
        progresso = 0f;
        barra.setScaleX(0f);
        vibra(300);
    }

    /** Un tocco breve (senza tenere premuto). */
    private void alToccoSingolo() {
        long ora = SystemClock.uptimeMillis();
        EmergencyEngine.Stato s = ctrl.stato();
        switch (s.fase) {
            case CONTO:
            case PAUSA: {
                // Per annullare/fermare servono 5 tocchi brevi di fila (ognuno entro 1,5 s dal precedente).
                // I tocchi nel primo secondo e mezzo dall'avvio non contano.
                if (s.fase == EmergencyEngine.Fase.CONTO && ora - avvioConto < IGNORA_DOPO_AVVIO_MS) {
                    stato.setText("Attendi un attimo, poi 5 tocchi di fila");
                    return;
                }
                int c = conta.registra(ora);
                h.removeCallbacks(resetConta);
                if (c >= ContaTocchi.OBIETTIVO) {
                    if (s.fase == EmergencyEngine.Fase.CONTO) ctrl.annulla(); else ctrl.ferma();
                    vibra(150);
                } else {
                    vibra(30);
                    stato.setText("Tocchi: " + c + " di " + ContaTocchi.OBIETTIVO);
                    h.postDelayed(resetConta, ContaTocchi.FINESTRA_MS + 200);
                }
                return;
            }
            case CHIAMATA:
                return;
            default:
                vibra(40);
                stato.setText("Non basta toccare: tieni lo schermo\ntoccato per 3 secondi");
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
            avvioConto = SystemClock.uptimeMillis();
        }
        if (s.fase != EmergencyEngine.Fase.RIPOSO) {
            progresso = 0f;
            barra.setScaleX(0f);
        }
        if (faseVista != s.fase) {
            conta.azzera();
            h.removeCallbacks(resetConta);
        }
        faseVista = s.fase;
        switch (s.fase) {
            case CONTO:
                coloraTasto(COL_TASTO_ATTIVO);
                tasto.setTextSize(22);
                tasto.setText("INVIO TRA " + s.secondi + "\n\nper annullare:\n5 tocchi di fila");
                stato.setText(conta.attuale() > 0
                        ? "Tocchi: " + conta.attuale() + " di " + ContaTocchi.OBIETTIVO
                        : "Chiamate e SMS in partenza");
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
                tasto.setText("Qualcuno ha risposto?\n\nper fermare:\n5 tocchi di fila");
                stato.setText(conta.attuale() > 0
                        ? "Tocchi: " + conta.attuale() + " di " + ContaTocchi.OBIETTIVO
                        : "Altrimenti chiamo il prossimo tra pochi secondi");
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
                            ? "Nessun numero salvato: tieni premuto\nVolume + per 3 secondi per aprire le Impostazioni"
                            : "Tieni lo schermo toccato per 3 secondi\n(una o più dita, dove vuoi) per chiamare aiuto (" + n + (n == 1 ? " numero" : " numeri") + " di emergenza)\nImpostazioni: tieni premuto Volume + per 3 secondi");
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
        } else {
            avviso.setText("Mancano permessi (SMS, telefono):\napri \"SalvaVita Impostazioni\" > Controlla permessi");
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
    protected void onPause() {
        // se la schermata perde il tocco (chiamata, tasto di accensione) il conteggio dei 3 secondi si ferma
        h.removeCallbacks(aggiornaPressione);
        h.removeCallbacks(apriImpostazioni);
        h.removeCallbacks(resetConta);
        volumeGiu = false;
        gesto = null;
        super.onPause();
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
