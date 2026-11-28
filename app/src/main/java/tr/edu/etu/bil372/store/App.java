package tr.edu.etu.bil372.store;

import javafx.application.Application;
import javafx.stage.Stage;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.service.PlayService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Navigator;
import tr.edu.etu.bil372.store.ui.common.Theme;

import java.io.IOException;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** JavaFX giriş noktası. Uygulama giriş ekranıyla açılır. */
public class App extends Application {

    private static final Logger LOG = Logger.getLogger(App.class.getName());

    @Override
    public void start(Stage stage) {
        setUpLogging();
        Theme.install();                                 // tema ve yazı boyutu her pencereye
        stage.setTitle("Dijital Oyun Mağazası");
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        Navigator.init(stage);
        Navigator.showLogin();
        stage.show();
    }

    /**
     * Pencere kapanınca: çalışan oyun varsa oturumu yazılır, sonra bağlantı kapanır (K-13).
     * Çıkıştaki gibi veritabanı işlerinin sırasına girer (K-10); en çok 5 sn beklenir.
     */
    @Override
    public void stop() {
        Background.finish("shutdown", () -> {
            PlayService.stopOnLogout();
            Session.end();
        }, 5);
    }

    /** Ayrıntılı hatalar app.log dosyasına yazılır; parolalar log'a yazılmaz. */
    private static void setUpLogging() {
        try {
            FileHandler handler = new FileHandler("app.log", true);
            handler.setFormatter(new SimpleFormatter());
            handler.setEncoding("UTF-8");
            Logger root = Logger.getLogger("");
            root.addHandler(handler);
            root.setLevel(Level.INFO);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "app.log açılamadı; log yalnızca konsola yazılacak", e);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
