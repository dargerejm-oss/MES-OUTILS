package fr.wifilibre.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Fournit le stockage SharedPreferences partagé par l'écran principal et la carte. */
final class PrefsStorage {

    private static final String PREFS_NAME = "wifi_libre";

    private PrefsStorage() {
    }

    static WifiStore.Storage of(Context context) {
        final SharedPreferences prefs =
                context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return new WifiStore.Storage() {
            @Override
            public String read(String key) {
                return prefs.getString(key, null);
            }

            @Override
            public void write(String key, String value) {
                prefs.edit().putString(key, value).apply();
            }
        };
    }
}
