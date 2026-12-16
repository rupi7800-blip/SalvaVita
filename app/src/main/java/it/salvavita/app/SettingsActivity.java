package it.salvavita.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Impostazioni: quanti numeri vuoi (aggiungi/togli), testo dell'SMS, prova, risparmio batteria. */
public class SettingsActivity extends Activity {

    private LinearLayout elenco;
    private EditText messaggio;
    private final List<EditText> campi = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.parseColor("#080506"));
        getWindow().setNavigationBarColor(Color.parseColor("#080506"));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#080506"));
        scroll.setFillViewport(true);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(48), dp(20), dp(32));
        scroll.addView(col);

        col.addView(titolo("Numeri di emergenza"));
        col.addView(nota("Verranno chiamati in ordine e riceveranno tutti l'SMS. Puoi metterne quanti vuoi. "
                + "Numeri molto corti (come 112 o 118) vengono solo chiamati, senza SMS, e su molti telefoni "
                + "Android li apre soltanto sul tastierino senza comporli: se li metti, mettili per ultimi."));

        elenco = new LinearLayout(this);
        elenco.setOrientation(LinearLayout.VERTICAL);
        col.addView(elenco);
        for (String n : Prefs.numeri(this)) aggiungiRiga(n);
        if (campi.isEmpty()) aggiungiRiga("");

        Button piu = bottone("+ Aggiungi numero");
        piu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { aggiungiRiga(""); }
        });
        col.addView(piu);

        TextView t2 = titolo("Testo dell'SMS");
        t2.setPadding(0, dp(28), 0, 0);
        col.addView(t2);
        col.addView(nota("Se il telefono conosce la posizione, il link alla mappa viene aggiunto da solo."));
        messaggio = campoTesto(Prefs.messaggio(this));
        messaggio.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        messaggio.setMinLines(3);
        messaggio.setGravity(Gravity.TOP);
        col.addView(messaggio);

        TextView t3 = titolo("Controlli");
        t3.setPadding(0, dp(28), 0, 0);
        col.addView(t3);

        Button prova = bottone("Invia SMS di prova ai numeri");
        prova.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { inviaProva(); }
        });
        col.addView(prova);
        col.addView(nota("Manda solo un SMS con scritto che è una prova. Non chiama nessuno."));

        Button permessi = bottone("Controlla permessi (SMS, telefono, posizione)");
        permessi.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { apriPermessi(); }
        });
        col.addView(permessi);

        Button batteria = bottone("Non limitare l'app per il risparmio batteria");
        batteria.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chiediBatteria(); }
        });
        col.addView(batteria);

        Button salva = bottone("Salva ed esci");
        ((LinearLayout.LayoutParams) salva.getLayoutParams()).topMargin = dp(28);
        salva.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { salvaEdEsci(); }
        });
        col.addView(salva);

        TextView ver = nota("SalvaVita versione 2.5");
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, dp(20), 0, 0);
        col.addView(ver);

        setContentView(scroll);
    }

    private void aggiungiRiga(String numero) {
        final LinearLayout riga = new LinearLayout(this);
        riga.setOrientation(LinearLayout.HORIZONTAL);
        riga.setGravity(Gravity.CENTER_VERTICAL);

        final EditText e = campoTesto(numero);
        e.setHint("Numero di telefono");
        e.setInputType(InputType.TYPE_CLASS_PHONE);
        riga.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        campi.add(e);

        Button del = new Button(this);
        del.setText("Togli");
        del.setAllCaps(false);
        del.setTextColor(Color.parseColor("#C98A8E"));
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                campi.remove(e);
                elenco.removeView(riga);
            }
        });
        riga.addView(del);
        elenco.addView(riga);
    }

    /** Numeri puliti dai campi; null se qualcuno non è valido (e lo segna). */
    private List<String> leggiNumeri() {
        List<String> out = new ArrayList<>();
        boolean errore = false;
        for (EditText e : campi) {
            String grezzo = e.getText().toString().trim();
            if (grezzo.isEmpty()) continue;
            String n = Numeri.normalizza(grezzo);
            if (n.isEmpty()) {
                e.setError("Numero non valido (solo cifre, + iniziale)");
                errore = true;
            } else if (!out.contains(n)) {
                out.add(n);
            }
        }
        return errore ? null : out;
    }

    private void salvaEdEsci() {
        List<String> numeri = leggiNumeri();
        if (numeri == null) return;
        if (numeri.isEmpty()) {
            Toast.makeText(this, "Salva almeno un numero, altrimenti il tasto non può chiamare nessuno", Toast.LENGTH_LONG).show();
        }
        Prefs.salvaNumeri(this, numeri);
        Prefs.salvaMessaggio(this, messaggio.getText().toString());
        finish();
    }

    private void inviaProva() {
        List<String> numeri = leggiNumeri();
        if (numeri == null) return;
        int n = EmergencyController.get(this).inviaProva(numeri);
        String msg;
        if (n < 0) msg = "Manca il permesso per gli SMS";
        else if (n == 0) msg = "Nessun numero adatto agli SMS";
        else msg = "Prova avviata per " + n + (n == 1 ? " numero" : " numeri") + ": controlla che arrivi";
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void apriPermessi() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Toast.makeText(this, "Apri le impostazioni di Android > App > SalvaVita > Permessi", Toast.LENGTH_LONG).show();
        }
    }

    private void chiediBatteria() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Toast.makeText(this, "Già fatto: l'app non è limitata", Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignorata) {
                Toast.makeText(this, "Apri le impostazioni batteria del telefono", Toast.LENGTH_LONG).show();
            }
        }
    }

    private TextView titolo(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.parseColor("#D9A3A6"));
        t.setTextSize(20);
        return t;
    }

    private TextView nota(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.parseColor("#8A7173"));
        t.setTextSize(14);
        t.setPadding(0, dp(4), 0, dp(8));
        return t;
    }

    private EditText campoTesto(String valore) {
        EditText e = new EditText(this);
        e.setText(valore);
        e.setTextColor(Color.parseColor("#E8D5D6"));
        e.setHintTextColor(Color.parseColor("#6B5557"));
        e.setTextSize(18);
        return e;
    }

    private Button bottone(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#E8D5D6"));
        b.setBackgroundColor(Color.parseColor("#4A1F22"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
