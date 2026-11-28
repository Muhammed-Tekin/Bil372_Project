package tr.edu.etu.bil372.store.ui.publisher;

import java.sql.SQLException;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.PublisherAchievement;
import tr.edu.etu.bil372.store.model.PublisherProduct;
import tr.edu.etu.bil372.store.service.PublisherService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;

/**
 * Yayıncı başarımları (FR-15). Başarım oyunun zayıf varlığıdır (oyun + numara); yeni
 * başarımın numarası oyundaki en büyük numaranın bir fazlasıdır. Satıra tıklayınca form
 * düzenleme moduna geçer. Yayıncı başarımı silemez (02_roles.sql: DELETE yetkisi yok);
 * oyuncuların açtığı başarımlar player_achievements'ta bunlara bağlıdır.
 */
public class AchievementsController {

    private final PublisherService publisher = new PublisherService();
    /** Düzenlenen başarımın numarası; yeni başarımda null. */
    private Integer editingNo;

    @FXML
    private ComboBox<PublisherProduct> gameBox;
    @FXML
    private Label countLabel;
    @FXML
    private TableView<PublisherAchievement> table;
    @FXML
    private TableColumn<PublisherAchievement, String> noColumn;
    @FXML
    private TableColumn<PublisherAchievement, String> nameColumn;
    @FXML
    private TableColumn<PublisherAchievement, String> descriptionColumn;
    @FXML
    private TableColumn<PublisherAchievement, String> pointsColumn;
    @FXML
    private Label formTitle;
    @FXML
    private TextField nameField;
    @FXML
    private TextField descriptionField;
    @FXML
    private TextField pointsField;
    @FXML
    private Button saveButton;
    @FXML
    private Button newButton;
    @FXML
    private Label statusLabel;

    @FXML
    private void initialize() {
        Cells.text(noColumn, a -> String.valueOf(a.achNo()));
        Cells.text(nameColumn, PublisherAchievement::name);
        Cells.text(descriptionColumn, a -> a.description() == null ? "" : a.description());
        Cells.text(pointsColumn, a -> String.valueOf(a.points()));
        table.getSelectionModel().selectedItemProperty().addListener((obs, o, a) -> {
            if (a != null) {
                editing(a);
            }
        });
        table.setOnMouseClicked(e -> setStatus("", false));
        gameBox.valueProperty().addListener((obs, o, g) -> {
            setStatus("", false);
            onNew();
            loadAchievements();
        });
        setFormEnabled(false);
        setStatus("", false);
        Background.run("publisher-games", publisher::products, list -> {
            gameBox.setItems(FXCollections.observableArrayList(
                    list.stream().filter(PublisherProduct::isGame).toList()));
            if (!gameBox.getItems().isEmpty()) {
                gameBox.setValue(gameBox.getItems().get(0));
            } else {
                countLabel.setText("Henüz oyununuz yok; önce \"Ürünlerim\"den oyun ekleyin.");
            }
        }, null);
    }

    @FXML
    private void onNew() {
        editingNo = null;
        table.getSelectionModel().clearSelection();
        formTitle.setText("Yeni başarım");
        saveButton.setText("Ekle");
        nameField.clear();
        descriptionField.clear();
        pointsField.setText("10");
    }

    @FXML
    private void onSave() {
        PublisherProduct game = gameBox.getValue();
        if (game == null) {
            return;
        }
        int points;
        try {
            points = Integer.parseInt(pointsField.getText().strip());
        } catch (NumberFormatException e) {
            setStatus("Puan 5 ile 100 arasında bir tam sayı olmalı.", true);
            return;
        }
        Integer achNo = editingNo;
        String name = nameField.getText();
        String description = descriptionField.getText();
        saveButton.setDisable(true);
        Background.run("achievement-save", () -> {
            try {
                publisher.saveAchievement(game.productId(), achNo, name, description, points);
                return null;
            } catch (SQLException e) {
                return DbErrors.message(e);
            } catch (IllegalArgumentException e) {
                return e.getMessage();
            }
        }, error -> {
            if (error != null) {
                setStatus(error, true);
                return;
            }
            setStatus("\"" + name.strip() + "\" " + (achNo == null ? "eklendi." : "kaydedildi."), false);
            onNew();
            loadAchievements();
        }, () -> saveButton.setDisable(false));
    }

    private void loadAchievements() {
        PublisherProduct game = gameBox.getValue();
        setFormEnabled(game != null);
        if (game == null) {
            table.getItems().clear();
            return;
        }
        Background.run("publisher-achievements", () -> publisher.achievements(game.productId()), list -> {
            table.setItems(FXCollections.observableArrayList(list));
            int points = list.stream().mapToInt(PublisherAchievement::points).sum();
            countLabel.setText(list.size() + " başarım · toplam " + points + " puan");
        }, null);
    }

    private void editing(PublisherAchievement a) {
        editingNo = a.achNo();
        formTitle.setText("Başarım " + a.achNo() + " düzenleniyor");
        saveButton.setText("Kaydet");
        nameField.setText(a.name());
        descriptionField.setText(a.description() == null ? "" : a.description());
        pointsField.setText(String.valueOf(a.points()));
    }

    private void setFormEnabled(boolean enabled) {
        nameField.setDisable(!enabled);
        descriptionField.setDisable(!enabled);
        pointsField.setDisable(!enabled);
        saveButton.setDisable(!enabled);
        newButton.setDisable(!enabled);
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }
}
