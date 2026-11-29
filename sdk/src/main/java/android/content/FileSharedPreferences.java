package android.content;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.qualcomm.robotcore.util.RobotLog;

/**
 * {@link SharedPreferences} kept in one XML file, in the format Android writes
 * ({@code <map><float name="x" value="1.5" />...</map>}). A file that can't be read starts empty
 * (with a warning in the log), as on Android.
 */
final class FileSharedPreferences implements SharedPreferences {
    private static final Object PRESENT = new Object();

    private final File file;
    private final Map<String, Object> values = new HashMap<String, Object>();
    private final WeakHashMap<OnSharedPreferenceChangeListener, Object> listeners =
            new WeakHashMap<OnSharedPreferenceChangeListener, Object>();

    FileSharedPreferences(File file) {
        this.file = file;
        if (file.isFile()) {
            try {
                values.putAll(read(file));
            } catch (Exception e) {
                RobotLog.ww("SharedPreferences", "Can't read " + file + ", starting empty: " + e);
            }
        }
    }

    // ---- reading ---------------------------------------------------------------------------------

    @Override
    public synchronized Map<String, ?> getAll() {
        Map<String, Object> copy = new HashMap<String, Object>();
        for (Map.Entry<String, Object> e : values.entrySet()) copy.put(e.getKey(), copyOf(e.getValue()));
        return copy;
    }

    @Override
    public synchronized String getString(String key, String defValue) {
        Object v = values.get(key);
        return v != null ? (String) v : defValue;
    }

    @Override
    @SuppressWarnings("unchecked")
    public synchronized Set<String> getStringSet(String key, Set<String> defValues) {
        Object v = values.get(key);
        return v != null ? Collections.unmodifiableSet(new LinkedHashSet<String>((Set<String>) v)) : defValues;
    }

    @Override
    public synchronized int getInt(String key, int defValue) {
        Object v = values.get(key);
        return v != null ? (Integer) v : defValue;
    }

    @Override
    public synchronized long getLong(String key, long defValue) {
        Object v = values.get(key);
        return v != null ? (Long) v : defValue;
    }

    @Override
    public synchronized float getFloat(String key, float defValue) {
        Object v = values.get(key);
        return v != null ? (Float) v : defValue;
    }

    @Override
    public synchronized boolean getBoolean(String key, boolean defValue) {
        Object v = values.get(key);
        return v != null ? (Boolean) v : defValue;
    }

    @Override
    public synchronized boolean contains(String key) {
        return values.containsKey(key);
    }

    @Override
    public Editor edit() {
        return new EditorImpl();
    }

    @Override
    public synchronized void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        listeners.put(listener, PRESENT);
    }

    @Override
    public synchronized void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        listeners.remove(listener);
    }

    private static Object copyOf(Object v) {
        return v instanceof Set ? new HashSet<Object>((Set<?>) v) : v;
    }

    // ---- writing ---------------------------------------------------------------------------------

    private final class EditorImpl implements Editor {
        /** Key -> new value; {@code this} marks a removal. */
        private final Map<String, Object> changes = new LinkedHashMap<String, Object>();
        private boolean clear;

        private Editor put(String key, Object value) {
            synchronized (this) {
                changes.put(key, value == null ? this : value);
            }
            return this;
        }

        @Override
        public Editor putString(String key, String value) {
            return put(key, value);
        }

        @Override
        public Editor putStringSet(String key, Set<String> values) {
            return put(key, values == null ? null : new LinkedHashSet<String>(values));
        }

        @Override
        public Editor putInt(String key, int value) {
            return put(key, value);
        }

        @Override
        public Editor putLong(String key, long value) {
            return put(key, value);
        }

        @Override
        public Editor putFloat(String key, float value) {
            return put(key, value);
        }

        @Override
        public Editor putBoolean(String key, boolean value) {
            return put(key, value);
        }

        @Override
        public Editor remove(String key) {
            return put(key, null);
        }

        @Override
        public synchronized Editor clear() {
            clear = true;
            return this;
        }

        @Override
        public boolean commit() {
            List<String> changed = new ArrayList<String>();
            List<OnSharedPreferenceChangeListener> notify;
            boolean saved;
            synchronized (FileSharedPreferences.this) {
                synchronized (this) {
                    // As Android: clear() first, whatever order it was called in, then the edits.
                    if (clear) {
                        changed.addAll(values.keySet());
                        values.clear();
                    }
                    for (Map.Entry<String, Object> e : changes.entrySet()) {
                        Object v = e.getValue();
                        if (v == this) {
                            if (values.remove(e.getKey()) != null || clear) changed.add(e.getKey());
                        } else if (!v.equals(values.get(e.getKey())) || clear) {
                            values.put(e.getKey(), v);
                            changed.add(e.getKey());
                        }
                    }
                    clear = false;
                    changes.clear();
                }
                saved = write();
                notify = new ArrayList<OnSharedPreferenceChangeListener>(listeners.keySet());
            }
            for (String key : new LinkedHashSet<String>(changed)) {
                for (OnSharedPreferenceChangeListener l : notify) l.onSharedPreferenceChanged(FileSharedPreferences.this, key);
            }
            return saved;
        }

        @Override
        public void apply() {
            commit();
        }
    }

    // ---- the file --------------------------------------------------------------------------------

    /** Writes all values (caller holds the lock): to a temporary file, then over the old one. */
    private boolean write() {
        try {
            File dir = file.getParentFile();
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("can't create " + dir);
            Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            Element map = doc.createElement("map");
            doc.appendChild(map);
            for (Map.Entry<String, Object> e : new TreeMap<String, Object>(values).entrySet()) {
                Object v = e.getValue();
                Element el;
                if (v instanceof String) {
                    el = doc.createElement("string");
                    el.setTextContent((String) v);
                } else if (v instanceof Set) {
                    el = doc.createElement("set");
                    for (Object s : (Set<?>) v) {
                        Element item = doc.createElement("string");
                        item.setTextContent(String.valueOf(s));
                        el.appendChild(item);
                    }
                } else {
                    el = doc.createElement(v instanceof Integer ? "int" : v instanceof Long ? "long"
                            : v instanceof Float ? "float" : "boolean");
                    el.setAttribute("value", String.valueOf(v));
                }
                el.setAttribute("name", e.getKey());
                map.appendChild(el);
            }
            Transformer t = TransformerFactory.newInstance().newTransformer();
            t.setOutputProperty(OutputKeys.INDENT, "yes");
            t.setOutputProperty(OutputKeys.ENCODING, "utf-8");
            t.setOutputProperty(OutputKeys.STANDALONE, "yes");
            t.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4");
            File tmp = new File(dir, file.getName() + ".tmp");
            t.transform(new DOMSource(doc), new StreamResult(tmp));
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (Exception e) {
            RobotLog.ee("SharedPreferences", "Can't save " + file + ": " + e);
            return false;
        }
    }

    private static Map<String, Object> read(File file) throws Exception {
        Map<String, Object> out = new HashMap<String, Object>();
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file);
        NodeList list = doc.getDocumentElement().getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            Node n = list.item(i);
            if (!(n instanceof Element)) continue;
            Element e = (Element) n;
            String name = e.getAttribute("name");
            String value = e.getAttribute("value");
            String tag = e.getTagName();
            if (tag.equals("string")) out.put(name, e.getTextContent());
            else if (tag.equals("int")) out.put(name, Integer.parseInt(value));
            else if (tag.equals("long")) out.put(name, Long.parseLong(value));
            else if (tag.equals("float")) out.put(name, Float.parseFloat(value));
            else if (tag.equals("boolean")) out.put(name, Boolean.parseBoolean(value));
            else if (tag.equals("set")) {
                Set<String> set = new LinkedHashSet<String>();
                NodeList items = e.getElementsByTagName("string");
                for (int k = 0; k < items.getLength(); k++) set.add(items.item(k).getTextContent());
                out.put(name, set);
            }
        }
        return out;
    }
}
