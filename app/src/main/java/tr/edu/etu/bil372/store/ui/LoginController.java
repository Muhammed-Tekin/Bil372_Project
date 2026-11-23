package tr.edu.etu.bil372.store.ui;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.service.AuthService;
import tr.edu.etu.bil372.store.ui.common.Navigator;

/** Giriş ekranı (FR-01). Giriş arka planda yapılır; arayüz donmaz. */
public class LoginController {

    private final AuthService authService = new AuthService();

    @FXML
    private TextField usernameField;
    @FXML
    private PasswordField passwordField;
    @FXML
    private Button loginButton;
    @FXML
    private Label errorLabel;

    @FXML
    private void initialize() {
        errorLabel.setText("");
        loginButton.setDefaultButton(true);   // Enter ile giriş
    }

    @FXML
    private void onLogin() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();
        if (username.isEmpty() || password.isEmpty()) {
            errorLabel.setText("Kullanıcı adı ve parola girin.");
            return;
        }

        Task<Session> task = new Task<>() {
            @Override
            protected Session call() throws Exception {
                return authService.login(username, password);
            }
        };
        task.setOnSucceeded(e -> Navigator.showMainMenu(task.getValue().role()));
        task.setOnFailed(e -> {
            setBusy(false);
            passwordField.clear();
            errorLabel.setText(DbErrors.message(task.getException()));
        });

        setBusy(true);
        Thread thread = new Thread(task, "login");
        thread.setDaemon(true);
        thread.start();
    }

    private void setBusy(boolean busy) {
        loginButton.setDisable(busy);
        usernameField.setDisable(busy);
        passwordField.setDisable(busy);
        errorLabel.setText(busy ? "Giriş yapılıyor…" : errorLabel.getText());
    }
}
