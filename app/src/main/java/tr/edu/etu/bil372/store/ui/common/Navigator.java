package tr.edu.etu.bil372.store.ui.common;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import tr.edu.etu.bil372.store.db.Role;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;

/** Ekranlar arası geçiş. FXML dosyaları resources/fxml altındadır. */
public final class Navigator {

    private static final String STYLESHEET = "/css/app.css";
    private static Stage stage;

    private Navigator() {
    }

    public static void init(Stage primaryStage) {
        stage = primaryStage;
    }

    public static void showLogin() {
        setRoot(load("login.fxml"));
    }

    /** Rolün ana menüsünü açar: player/main.fxml, publisher/main.fxml, admin/main.fxml */
    public static void showMainMenu(Role role) {
        setRoot(load(role.propertyPrefix() + "/main.fxml"));
    }

    /** resources/fxml altındaki bir ekranı yükler; dosya yoksa null döner. */
    public static Parent loadIfExists(String fxmlPath) {
        URL url = Navigator.class.getResource("/fxml/" + fxmlPath);
        return url == null ? null : load(url);
    }

    public static Parent load(String fxmlPath) {
        URL url = Navigator.class.getResource("/fxml/" + fxmlPath);
        if (url == null) {
            throw new IllegalStateException("Ekran bulunamadı: " + fxmlPath);
        }
        return load(url);
    }

    private static Parent load(URL url) {
        try {
            return FXMLLoader.load(url);
        } catch (IOException e) {
            throw new UncheckedIOException("Ekran yüklenemedi: " + url, e);
        }
    }

    private static void setRoot(Parent root) {
        if (stage.getScene() == null) {
            Scene scene = new Scene(root, 1100, 700);
            URL css = Navigator.class.getResource(STYLESHEET);
            if (css != null) {
                scene.getStylesheets().add(css.toExternalForm());
            }
            stage.setScene(scene);
        } else {
            stage.getScene().setRoot(root);
        }
    }
}
