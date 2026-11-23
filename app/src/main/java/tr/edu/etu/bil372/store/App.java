package tr.edu.etu.bil372.store;

import javafx.application.Application;
import javafx.stage.Stage;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.ui.common.Navigator;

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
        stage.setTitle("Dijital Oyun Mağazası");
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        Navigator.init(stage);
        Navigator.showLogin();
        stage.show();
    }

    @Override
    public void stop() {
        Session.end();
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
