package tr.edu.etu.bil372.store.ui.admin;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.NewPublisher;
import tr.edu.etu.bil372.store.model.UserRow;
import tr.edu.etu.bil372.store.repository.AdminRepository;
import tr.edu.etu.bil372.store.service.AdminService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Kullanıcı yönetimi (FR-17): kullanıcı arama, hesabı pasife alma / tekrar açma, yeni
 * yayıncı hesabı. admin_role users'ta yalnızca is_active'i değiştirebilir; yayıncı hesabı
 * create_publisher() ile açılır (parola veritabanında bcrypt ile hash'lenir, users ve
 * publishers birlikte yazılır).
 */
public class UsersController {

    /** Tür filtresi: ekrandaki ad → user_type (null: hepsi). */
    private static final Map<String, String> TYPES = new LinkedHashMap<>();

    static {
        TYPES.put("Hepsi", null);
        TYPES.put("Oyuncu", "PLAYER");
        TYPES.put("Yayıncı", "PUBLISHER");
        TYPES.put("Admin", "ADMIN");
    }

    private final AdminService admin = new AdminService();

    @FXML
    private TextField searchField;
    @FXML
    private ComboBox<String> typeBox;
    @FXML
    private CheckBox onlyInactiveBox;
    @FXML
    private Button searchButton;
    @FXML
    private Label countLabel;
    @FXML
    private Label statusLabel;
    @FXML
    private TableView<UserRow> table;
    @FXML
    private TableColumn<UserRow, String> usernameColumn;
    @FXML
    private TableColumn<UserRow, String> emailColumn;
    @FXML
    private TableColumn<UserRow, String> typeColumn;
    @FXML
    private TableColumn<UserRow, String> companyColumn;
    @FXML
    private TableColumn<UserRow, String> countryColumn;
    @FXML
    private TableColumn<UserRow, String> createdColumn;
    @FXML
    private TableColumn<UserRow, String> activeColumn;
    @FXML
    private TableColumn<UserRow, UserRow> actionColumn;

    @FXML
    private void initialize() {
        Cells.text(usernameColumn, UserRow::username);
        Cells.text(emailColumn, UserRow::email);
        Cells.text(typeColumn, UserRow::typeLabel);
        Cells.text(companyColumn, u -> u.companyName() == null ? "" : u.companyName());
        Cells.text(countryColumn, UserRow::country);
        Cells.text(createdColumn, u -> Formats.date(u.createdAt().toLocalDate()));
        Cells.text(activeColumn, u -> u.active() ? "Aktif" : "Pasif");
        Cells.buttons(actionColumn, this::actionsFor);

        typeBox.setItems(FXCollections.observableArrayList(TYPES.keySet()));
        typeBox.setValue("Hepsi");
        searchField.setOnAction(e -> onSearch());
        setStatus("", false);
        search(null);
    }

    @FXML
    private void onSearch() {
        setStatus("", false);
        search(null);
    }

    @FXML
    private void onNewPublisher() {
        Optional<NewPublisher> input = askPublisher();
        if (input.isEmpty()) {
            return;
        }
        NewPublisher p = input.get();
        Background.run("create-publisher", () -> {
            try {
                admin.createPublisher(p);
                return null;
            } catch (SQLException e) {
                return DbErrors.message(e);
            } catch (IllegalArgumentException e) {
                return e.getMessage();
            }
        }, error -> {
            if (error != null) {
                setStatus("Yayıncı hesabı açılamadı: " + error, true);
                return;
            }
            setStatus("\"" + p.companyName().strip() + "\" için \"" + p.username() + "\" yayıncı hesabı açıldı. "
                    + "Parolayı yayıncıya güvenli bir yoldan iletin.", false);
            searchField.setText(p.username());
            typeBox.setValue("Yayıncı");
            onlyInactiveBox.setSelected(false);
            search(null);
        }, null);
    }

    // ------------------------------------------------------------------

    private void search(Integer keepSelectedId) {
        String text = searchField.getText();
        String type = TYPES.get(typeBox.getValue());
        boolean onlyInactive = onlyInactiveBox.isSelected();
        searchButton.setDisable(true);
        Background.run("user-search", () -> admin.search(text, type, onlyInactive), list -> {
            table.setItems(FXCollections.observableArrayList(list));
            countLabel.setText(list.size() >= AdminRepository.SEARCH_LIMIT
                    ? "ilk " + AdminRepository.SEARCH_LIMIT + " sonuç; aramayı daraltın" : list.size() + " sonuç");
            if (keepSelectedId != null) {
                list.stream().filter(u -> u.userId() == keepSelectedId).findFirst().ifPresent(u -> {
                    table.getSelectionModel().select(u);
                    table.scrollTo(u);
                });
            }
        }, () -> searchButton.setDisable(false));
    }

    private List<Button> actionsFor(UserRow u) {
        if (u.userId() == Session.current().userId()) {
            return List.of();      // kendi hesabını pasife alamaz
        }
        return List.of(u.active()
                ? Cells.button("Pasife al", () -> setActive(u, false))
                : Cells.button("Aktif et", () -> setActive(u, true)));
    }

    private void setActive(UserRow u, boolean active) {
        if (!active) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "\"" + u.username() + "\" (" + u.typeLabel()
                    + ") pasife alınsın mı? Hesap giriş yapamaz; verileri silinmez ve sonra tekrar aktif edilebilir.");
            confirm.setHeaderText(null);
            confirm.setTitle("Hesabı pasife al");
            ButtonType yes = new ButtonType("Pasife al", ButtonBar.ButtonData.OK_DONE);
            ButtonType no = new ButtonType("Vazgeç", ButtonBar.ButtonData.CANCEL_CLOSE);
            confirm.getButtonTypes().setAll(yes, no);
            if (confirm.showAndWait().orElse(no) != yes) {
                return;
            }
        }
        table.setDisable(true);
        Background.run("user-active", () -> {
            try {
                admin.setActive(u, active);
                return null;
            } catch (SQLException e) {
                return DbErrors.message(e);
            } catch (IllegalArgumentException e) {
                return e.getMessage();
            }
        }, error -> {
            setStatus(error != null ? error
                    : "\"" + u.username() + "\" " + (active ? "tekrar aktif." : "pasife alındı."), error != null);
            search(u.userId());
        }, () -> table.setDisable(false));
    }

    /** Yeni yayıncı formu. İptalde boş döner; alan kuralları AdminService.validate'tedir. */
    private Optional<NewPublisher> askPublisher() {
        Dialog<NewPublisher> dialog = new Dialog<>();
        dialog.setTitle("Yeni yayıncı hesabı");
        dialog.setHeaderText("Yayıncı şirket ve giriş bilgileri");
        TextField company = new TextField();
        TextField taxNo = new TextField();
        taxNo.setPromptText("10 rakam");
        TextField website = new TextField();
        website.setPromptText("isteğe bağlı");
        TextField username = new TextField();
        username.setPromptText("3–30 karakter: harf, rakam, _ .");
        TextField email = new TextField();
        PasswordField password = new PasswordField();
        password.setPromptText("en az 8 karakter");
        TextField country = new TextField("TR");
        DatePicker birth = new DatePicker(LocalDate.now().minusYears(30));

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.addRow(0, new Label("Şirket adı"), company);
        grid.addRow(1, new Label("Vergi no"), taxNo);
        grid.addRow(2, new Label("Web sitesi"), website);
        grid.addRow(3, new Label("Kullanıcı adı"), username);
        grid.addRow(4, new Label("E-posta"), email);
        grid.addRow(5, new Label("Parola"), password);
        grid.addRow(6, new Label("Ülke"), country);
        grid.addRow(7, new Label("Yetkili doğum tarihi"), birth);
        Label error = new Label();
        error.getStyleClass().add("error");
        error.setWrapText(true);
        VBox content = new VBox(10, grid, error);
        content.setPrefWidth(440);
        dialog.getDialogPane().setContent(content);

        ButtonType create = new ButtonType("Hesabı aç", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Vazgeç", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(create, cancel);
        // Geçersiz bilgide pencere kapanmaz; hata altında gösterilir
        Button createButton = (Button) dialog.getDialogPane().lookupButton(create);
        createButton.addEventFilter(ActionEvent.ACTION, e -> {
            try {
                AdminService.validate(read(company, taxNo, website, username, email, password, country, birth));
            } catch (IllegalArgumentException ex) {
                error.setText(ex.getMessage());
                e.consume();
            }
        });
        dialog.setResultConverter(b -> b == create
                ? read(company, taxNo, website, username, email, password, country, birth) : null);
        return dialog.showAndWait();
    }

    private static NewPublisher read(TextField company, TextField taxNo, TextField website, TextField username,
                                     TextField email, PasswordField password, TextField country, DatePicker birth) {
        return new NewPublisher(username.getText().strip(), email.getText().strip(), password.getText(),
                country.getText().strip().toUpperCase(Locale.ROOT), birth.getValue(),
                company.getText().strip(), taxNo.getText().strip(), website.getText().strip());
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }
}
