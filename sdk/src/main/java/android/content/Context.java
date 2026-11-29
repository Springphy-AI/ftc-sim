package android.content;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import android.content.res.Resources;

/**
 * Stand-in for Android's Context, as far as robot code uses one: {@code hardwareMap.appContext}
 * for the app's package name and resources (to look up a view id for a camera monitor, say), and
 * {@link SharedPreferences}, which OpModes use to keep a setting from one run to the next. They are
 * saved under {@code <data dir>/shared_prefs/} in Android's own file format; the simulator gives
 * each robot its own data directory ({@code robot-data/robot1}, ...), so settings one robot saves
 * are not another robot's.
 */
public abstract class Context {
    public static final int MODE_PRIVATE = 0;
    /** Deprecated on Android and treated as {@link #MODE_PRIVATE} since Android 7. */
    public static final int MODE_WORLD_READABLE = 1;
    /** Deprecated on Android and treated as {@link #MODE_PRIVATE} since Android 7. */
    public static final int MODE_WORLD_WRITEABLE = 2;

    /** One object per file, as on Android, so every caller sees the others' changes. */
    private static final Map<File, FileSharedPreferences> OPEN = new HashMap<File, FileSharedPreferences>();

    private final File dataDir;

    /** The data directory {@code robot-data}, in the folder the simulator runs in. */
    protected Context() {
        this(new File("robot-data"));
    }

    protected Context(File dataDir) {
        this.dataDir = dataDir;
    }

    public abstract String getPackageName();

    public abstract Resources getResources();

    /** Where this context keeps its files. */
    public File getDataDir() {
        return dataDir;
    }

    public Context getApplicationContext() {
        return this;
    }

    /** The preferences called {@code name}, read from disk the first time they're asked for. */
    public SharedPreferences getSharedPreferences(String name, int mode) {
        if (name == null) name = "null";   // as Android
        File file = new File(new File(dataDir, "shared_prefs"), name + ".xml").getAbsoluteFile();
        synchronized (OPEN) {
            FileSharedPreferences p = OPEN.get(file);
            if (p == null) {
                p = new FileSharedPreferences(file);
                OPEN.put(file, p);
            }
            return p;
        }
    }
}
