package fr.wifilibre.app;

import android.app.Application;
import android.content.Intent;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Attrape les plantages non gérés et affiche le détail dans CrashActivity,
 * au lieu d'un simple « l'application s'est arrêtée ».
 */
public class WifiLibreApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                StringWriter sw = new StringWriter();
                throwable.printStackTrace(new PrintWriter(sw));
                String report = "Thread : " + thread.getName() + "\n\n" + sw;

                Intent intent = new Intent(this, CrashActivity.class);
                intent.putExtra(CrashActivity.EXTRA_REPORT, report);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
            } catch (Throwable ignored) {
                // Si l'écran d'erreur échoue, on laisse le système gérer le plantage.
            }

            if (previous != null) {
                previous.uncaughtException(thread, throwable);
            }
        });
    }
}
