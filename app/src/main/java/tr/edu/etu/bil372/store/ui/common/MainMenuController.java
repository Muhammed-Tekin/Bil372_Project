package tr.edu.etu.bil372.store.ui.common;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.service.AuthService;
import tr.edu.etu.bil372.store.service.PlayService;

/**
 * Üç rolün ana menüsü için ortak controller (player/main.fxml, publisher/main.fxml,
 * admin/main.fxml). Soldaki her düğmenin userData'sı açacağı ekranın FXML yoludur;
 * ekran henüz yazılmadıysa yerine bilgi metni gösterilir.
 */
public class MainMenuController {

    private final AuthService authService = new AuthService();

    @FXML
    private BorderPane root;
    @FXML
    private Label userLabel;
    @FXML
    private VBox menu;

    @FXML
    private void initialize() {
        Session session = Session.current();
        userLabel.setText(session.username() + " · " + session.role().displayName());
        // İlk menü öğesini aç
        menu.getChildren().stream()
                .filter(n -> n instanceof Button)
                .map(n -> (Button) n)
                .findFirst()
                .ifPresent(this::open);
    }

    @FXML
    private void onMenu(ActionEvent event) {
        open((Button) event.getSource());
    }

    /**
     * Çıkış da veritabanı işlerinin sırasına girer (K-10): bekleyen bir sorgu varsa önce o
     * biter, bağlantı ondan sonra kapanır. Doğrudan kapatılsaydı çalışan sorgu kapanmış
     * bağlantıya çarpar ve giriş ekranında gereksiz bir hata görünürdü.
     */
    @FXML
    private void onLogout() {
        menu.setDisable(true);
        Background.run("logout", () -> {
            // Çalışan oyun varsa oturumu kaydedilir (FR-06); hata çıkışı engellemez
            PlayService.stopOnLogout();
            authService.logout();
            return null;
        }, done -> Navigator.showLogin(), null);
    }

    private void open(Button button) {
        menu.getChildren().forEach(n -> n.getStyleClass().remove("selected"));
        button.getStyleClass().add("selected");
        try {
            Parent screen = Navigator.loadIfExists((String) button.getUserData());
            root.setCenter(screen != null ? screen : placeholder(button.getText()));
        } catch (RuntimeException e) {
            Alerts.error(e);
        }
    }

    private static Node placeholder(String screenName) {
        Label label = new Label(screenName + " ekranı henüz yapılmadı.");
        label.getStyleClass().add("placeholder");
        VBox box = new VBox(label);
        box.setAlignment(Pos.CENTER);
        return box;
    }
}
