package tr.edu.etu.bil372.store.ui.common;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import javafx.collections.ListChangeListener;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.scene.layout.Region;
import javafx.stage.Window;

/**
 * Görünüm ayarları (Ayarlar ekranı, FR-21): açık/koyu tema ve yazı boyutu. Ayarlar
 * veritabanına değil bu bilgisayara kaydedilir (java.util.prefs; Windows'ta kayıt
 * defterinde kullanıcıya özel); uygulama tekrar açıldığında hatırlanır.
 *
 * <p>Stil dosyaları: her zaman app.css; koyu temada ayrıca dark.css, büyük yazıda large.css.
 * {@link #install()} uygulama açılırken bir kez çağrılır ve o andan sonra açılan her pencereye
 * (ana pencere, uyarılar, diyaloglar) aynı dosyaları ekler; ayar değişince açık pencerelerin
 * hepsi hemen güncellenir.
 */
public final class Theme {

    private static final Logger LOG = Logger.getLogger(Theme.class.getName());

    public enum Mode {
        LIGHT("Açık"), DARK("Koyu");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum FontSize {
        NORMAL("Normal"), LARGE("Büyük");

        private final String label;

        FontSize(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final String KEY_MODE = "theme";
    private static final String KEY_FONT = "fontSize";
    private static final Preferences PREFS = Preferences.userNodeForPackage(Theme.class);

    private static Mode mode = read(KEY_MODE, Mode.class, Mode.LIGHT);
    private static FontSize fontSize = read(KEY_FONT, FontSize.class, FontSize.NORMAL);

    private Theme() {
    }

    /** Açılan her pencereye seçili stil dosyalarını ekler. App.start'ta bir kez çağrılır. */
    public static void install() {
        Window.getWindows().addListener((ListChangeListener<Window>) change -> {
            while (change.next()) {
                for (Window w : change.getAddedSubList()) {
                    if (w.getScene() != null) {
                        apply(w.getScene());
                    }
                    w.sceneProperty().addListener((obs, old, scene) -> {
                        if (scene != null) {
                            apply(scene);
                        }
                    });
                }
            }
        });
    }

    public static Mode mode() {
        return mode;
    }

    public static FontSize fontSize() {
        return fontSize;
    }

    /** Ayarı kaydeder ve açık bütün pencerelere uygular. */
    public static void set(Mode newMode, FontSize newSize) {
        mode = newMode;
        fontSize = newSize;
        PREFS.put(KEY_MODE, newMode.name());
        PREFS.put(KEY_FONT, newSize.name());
        try {
            PREFS.flush();
        } catch (BackingStoreException e) {
            LOG.log(Level.WARNING, "Görünüm ayarı kaydedilemedi; bu oturumda geçerli", e);
        }
        for (Window w : Window.getWindows()) {
            if (w.getScene() != null) {
                apply(w.getScene());
            }
        }
    }

    /** Sahnenin stil dosyalarını seçili ayara göre baştan kurar. */
    public static void apply(Scene scene) {
        List<String> sheets = new ArrayList<>();
        add(sheets, "/css/app.css");
        if (mode == Mode.DARK) {
            add(sheets, "/css/dark.css");
        }
        if (fontSize == FontSize.LARGE) {
            add(sheets, "/css/large.css");
        }
        scene.getStylesheets().setAll(sheets);
        // Uyarı ve diyaloglarda yazı büyüyünce metin kesilmesin: yükseklik içeriğe göre
        if (scene.getRoot() instanceof DialogPane pane) {
            pane.setMinHeight(Region.USE_PREF_SIZE);
        }
    }

    private static void add(List<String> sheets, String path) {
        URL url = Theme.class.getResource(path);
        if (url != null) {
            sheets.add(url.toExternalForm());
        }
    }

    private static <E extends Enum<E>> E read(String key, Class<E> type, E fallback) {
        try {
            return Enum.valueOf(type, PREFS.get(key, fallback.name()));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
