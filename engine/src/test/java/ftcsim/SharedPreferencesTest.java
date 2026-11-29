package ftcsim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import com.qualcomm.robotcore.hardware.HardwareMap;

import ftcsim.runner.TeamCodeCompiler;

/**
 * hardwareMap.appContext.getSharedPreferences(...): what OpModes save to keep a setting (a taught
 * position, a tuned speed) from one run to the next, kept per robot in Android's file format.
 */
class SharedPreferencesTest {

    @Test
    void valuesOfEveryTypeAreSavedInAndroidsFormat(@TempDir Path dir) throws Exception {
        SharedPreferences p = new Application(dir.toFile()).getSharedPreferences("Auto_Blue", Context.MODE_PRIVATE);
        assertEquals(1300f, p.getFloat("launcherTps", 1300f), "a missing key gives the default");
        assertFalse(p.contains("launcherTps"));

        assertTrue(p.edit().putFloat("launcherTps", 1425.5f).putInt("count", 4).putLong("ms", 1L << 40)
                .putBoolean("calibrated", true).putString("note", "x < 5 & \"y\"").putStringSet("zones", Set.of("A"))
                .commit());
        assertEquals(1425.5f, p.getFloat("launcherTps", 0), 0f);
        assertEquals(4, p.getInt("count", 0));
        assertEquals(1L << 40, p.getLong("ms", 0));
        assertTrue(p.getBoolean("calibrated", false));
        assertEquals("x < 5 & \"y\"", p.getString("note", null));
        assertEquals(Set.of("A"), p.getStringSet("zones", null));

        String xml = Files.readString(dir.resolve("shared_prefs/Auto_Blue.xml"));
        assertTrue(xml.contains("<float name=\"launcherTps\" value=\"1425.5\""), xml);
        assertTrue(xml.contains("<boolean name=\"calibrated\" value=\"true\""), xml);
    }

    @Test
    void aFileAndroidWroteIsReadBack(@TempDir Path dir) throws Exception {
        // As a Control Hub writes it (copied off with adb, say).
        Files.createDirectories(dir.resolve("shared_prefs"));
        Files.writeString(dir.resolve("shared_prefs/tuning.xml"),
                "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
                        + "    <float name=\"shotX\" value=\"-1200.5\" />\n"
                        + "    <int name=\"pulses\" value=\"4\" />\n"
                        + "    <string name=\"alliance\">blue</string>\n"
                        + "    <set name=\"seen\">\n        <string>a</string>\n        <string>b</string>\n    </set>\n"
                        + "</map>\n");
        SharedPreferences p = new Application(dir.toFile()).getSharedPreferences("tuning", Context.MODE_PRIVATE);
        assertEquals(-1200.5f, p.getFloat("shotX", 0), 0f);
        assertEquals(4, p.getInt("pulses", 0));
        assertEquals("blue", p.getString("alliance", null));
        assertEquals(Set.of("a", "b"), p.getStringSet("seen", null));
        assertEquals(4, p.getAll().size());
    }

    @Test
    void clearAndRemoveWorkAsOnAndroid(@TempDir Path dir) {
        SharedPreferences p = new Application(dir.toFile()).getSharedPreferences("p", Context.MODE_PRIVATE);
        p.edit().putInt("a", 1).putInt("b", 2).commit();
        List<String> changed = new ArrayList<>();
        SharedPreferences.OnSharedPreferenceChangeListener l = (prefs, key) -> changed.add(key);
        p.registerOnSharedPreferenceChangeListener(l);
        // clear() runs first, whatever order it's called in; a null value removes the key.
        p.edit().putInt("c", 3).clear().putString("b", null).apply();
        assertEquals(Set.of("c"), p.getAll().keySet());
        assertTrue(changed.containsAll(List.of("a", "b", "c")), changed.toString());
        p.unregisterOnSharedPreferenceChangeListener(l);
    }

    @Test
    void eachContextKeepsItsOwn(@TempDir Path dir) {
        // As the simulator gives each robot its own data directory, like its own Control Hub.
        SharedPreferences one = new Application(dir.resolve("robot1").toFile()).getSharedPreferences("auto", 0);
        SharedPreferences two = new Application(dir.resolve("robot2").toFile()).getSharedPreferences("auto", 0);
        one.edit().putBoolean("calibrated", true).commit();
        assertFalse(two.contains("calibrated"));
        // Asking again for the same file gives the same preferences, changes included.
        assertTrue(new Application(dir.resolve("robot1").toFile()).getSharedPreferences("auto", 0).getBoolean("calibrated", false));
    }

    @Test
    void teamCodeUsesThemThroughTheHardwareMap(@TempDir Path dir) throws Exception {
        Path src = dir.resolve("teamcode/org/firstinspires/ftc/teamcode");
        Files.createDirectories(src);
        Files.writeString(src.resolve("ShotMemory.java"), String.join("\n",
                "package org.firstinspires.ftc.teamcode;",
                "import android.content.Context;",
                "import android.content.SharedPreferences;",
                "import com.qualcomm.robotcore.hardware.HardwareMap;",
                "public class ShotMemory {",
                "    public static float teachAndRecall(HardwareMap hardwareMap) {",
                "        SharedPreferences memory = hardwareMap.appContext.getSharedPreferences(\"RoboGoatsAuto_Blue_v1\", Context.MODE_PRIVATE);",
                "        float before = memory.getFloat(\"shotX\", Float.NaN);",
                "        memory.edit().putFloat(\"shotX\", 812.5f).putBoolean(\"calibrated\", true).apply();",
                "        return before;",
                "    }",
                "}"));
        TeamCodeCompiler.Result build = new TeamCodeCompiler(
                List.of(new TeamCodeCompiler.SourceRoot(dir.resolve("teamcode"), false)), dir.resolve("build")).compile();
        assertTrue(build.ok(), build.message() + " " + build.problems());
        Method m = build.loader().loadClass("org.firstinspires.ftc.teamcode.ShotMemory").getMethod("teachAndRecall", HardwareMap.class);

        HardwareMap hw = new HardwareMap(new Application(dir.resolve("robot-data/robot1").toFile()));
        assertTrue(Float.isNaN((Float) m.invoke(null, hw)), "nothing saved yet");
        HardwareMap nextRun = new HardwareMap(new Application(dir.resolve("robot-data/robot1").toFile()));
        assertEquals(812.5f, (Float) m.invoke(null, nextRun), 0f, "the next run reads what the last one saved");
        assertTrue(Files.isRegularFile(dir.resolve("robot-data/robot1/shared_prefs/RoboGoatsAuto_Blue_v1.xml")));
    }
}
