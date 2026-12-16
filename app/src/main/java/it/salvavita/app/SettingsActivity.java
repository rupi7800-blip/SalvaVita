package it.salvavita.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Impostazioni: quanti numeri vuoi (aggiungi/togli) e testo dell'SMS. Tutto salvato sul telefono. */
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

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(24), dp(20), dp(32));
        scroll.addView(col);

        col.addView(titolo("Numeri di emergenza"));
        col.addView(nota("Verranno chiamati in ordine e riceveranno tutti l'SMS. Puoi metterne quanti vuoi."));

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

        Button salva = bottone("Salva ed esci");
        ((LinearLayout.LayoutParams) salva.getLayoutParams()).topMargin = dp(28);
        salva.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { salvaEdEsci(); }
        });
        col.addView(salva);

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

    private void salvaEdEsci() {
        List<String> numeri = new ArrayList<>();
        for (EditText e : campi) {
            String n = e.getText().toString().trim();
            if (!n.isEmpty()) numeri.add(n);
        }
        Prefs.salvaNumeri(this, numeri);
        Prefs.salvaMessaggio(this, messaggio.getText().toString());
        finish();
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
