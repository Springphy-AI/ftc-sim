package android.content;

import java.util.Map;
import java.util.Set;

/**
 * Android's key-value storage, as OpModes use it through
 * {@code hardwareMap.appContext.getSharedPreferences(name, Context.MODE_PRIVATE)} to keep settings
 * (a taught position, a tuned speed) from one run to the next. In the simulator each robot keeps
 * its own, in files on this computer ({@link Context}), the way each real robot keeps its own on
 * its Control Hub.
 */
public interface SharedPreferences {

    interface OnSharedPreferenceChangeListener {
        void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key);
    }

    interface Editor {
        Editor putString(String key, String value);

        Editor putStringSet(String key, Set<String> values);

        Editor putInt(String key, int value);

        Editor putLong(String key, long value);

        Editor putFloat(String key, float value);

        Editor putBoolean(String key, boolean value);

        Editor remove(String key);

        Editor clear();

        /** Saves the changes now; false if they couldn't be written to disk. */
        boolean commit();

        /** Saves the changes (here as soon as {@link #commit()} would). */
        void apply();
    }

    Map<String, ?> getAll();

    String getString(String key, String defValue);

    Set<String> getStringSet(String key, Set<String> defValues);

    int getInt(String key, int defValue);

    long getLong(String key, long defValue);

    float getFloat(String key, float defValue);

    boolean getBoolean(String key, boolean defValue);

    boolean contains(String key);

    Editor edit();

    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);

    void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);
}
