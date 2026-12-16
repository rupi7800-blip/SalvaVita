package it.salvavita.app;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Tiene vivo il processo mentre è in corso un'emergenza (notifica fissa con ANNULLA / FERMA).
 * La logica sta in EmergencyController: questo servizio serve solo a non farsi chiudere da Android.
 */
public class EmergencyService extends Service {

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        EmergencyController c = EmergencyController.get(this);
        try {
            Notification n = c.notificaCorrente();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(EmergencyController.ID_NOTIFICA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(EmergencyController.ID_NOTIFICA, n);
            }
        } catch (Exception e) {
            // senza primo piano l'emergenza prosegue lo stesso: le azioni dell'utente vanno eseguite comunque
        }
        String azione = intent == null ? null : intent.getAction();
        if (EmergencyController.AZ_ANNULLA.equals(azione)) c.annulla();
        else if (EmergencyController.AZ_FERMA.equals(azione)) c.ferma();
        if (c.stato().fase == EmergencyEngine.Fase.RIPOSO) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignorata) {
            // già tolto
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
