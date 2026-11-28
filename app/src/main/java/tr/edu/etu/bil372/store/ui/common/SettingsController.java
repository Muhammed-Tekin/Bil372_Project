package tr.edu.etu.bil372.store.ui.common;

import java.sql.SQLException;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.service.AuthService;

/**
 * Ayarlar (FR-21; üç rolün menüsünde ortak ekran). Görünüm: açık/koyu tema ve yazı boyutu;
 * seçildiği anda bütün pencerelere uygulanır ve bu bilgisayara kaydedilir (Theme). Hesap:
 * kullanıcı adı ve rol; parola değiştirme veritabanında change_password() ile yapılır.
 */
public class SettingsController {

    private final AuthService authService = new AuthService();

    @FXML
    private ToggleGroup themeGroup;
    @FXML
    private RadioButton lightRadio;
    @FXML
    private RadioButton darkRadio;
    @FXML
    private ToggleGroup fontGroup;
    @FXML
    private RadioButton normalRadio;
    @FXML
    private RadioButton largeRadio;
    @FXML
    private Label accountLabel;
    @FXML
    private PasswordField oldPassword;
    @FXML
    private PasswordField newPassword;
    @FXML
    private PasswordField repeatPassword;
    @FXML
    private Button changeButton;
    @FXML
    private Label statusLabel;

    @FXML
    private void initialize() {
        (Theme.mode() == Theme.Mode.DARK ? darkRadio : lightRadio).setSelected(true);
        (Theme.fontSize() == Theme.FontSize.LARGE ? largeRadio : normalRadio).setSelected(true);
        themeGroup.selectedToggleProperty().addListener((obs, o, n) -> applyLook());
        fontGroup.selectedToggleProperty().addListener((obs, o, n) -> applyLook());

        Session s = Session.current();
        accountLabel.setText(s.username() + " · " + s.role().displayName());
        repeatPassword.setOnAction(e -> onChangePassword());
        setStatus("", false);
    }

    @FXML
    private void onChangePassword() {
        String oldText = oldPassword.getText();
        String newText = newPassword.getText();
        String repeatText = repeatPassword.getText();
        setBusy(true);
        setStatus("Parola değiştiriliyor…", false);
        Background.run("change-password", () -> {
            try {
                authService.changePassword(oldText, newText, repeatText);
                return null;
            } catch (SQLException e) {
                return DbErrors.message(e);
            } catch (IllegalArgumentException e) {
                return e.getMessage();
            }
        }, error -> {
            if (error == null) {
                oldPassword.clear();
                newPassword.clear();
                repeatPassword.clear();
                setStatus("Parolanız değiştirildi. Bir sonraki girişte yeni parolanızı kullanın.", false);
            } else {
                setStatus(error, true);
            }
        }, () -> setBusy(false));
    }

    // ------------------------------------------------------------------

    private void applyLook() {
        Theme.Mode mode = darkRadio.isSelected() ? Theme.Mode.DARK : Theme.Mode.LIGHT;
        Theme.FontSize size = largeRadio.isSelected() ? Theme.FontSize.LARGE : Theme.FontSize.NORMAL;
        Theme.set(mode, size);
    }

    private void setBusy(boolean busy) {
        changeButton.setDisable(busy);
        oldPassword.setDisable(busy);
        newPassword.setDisable(busy);
        repeatPassword.setDisable(busy);
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }
}
