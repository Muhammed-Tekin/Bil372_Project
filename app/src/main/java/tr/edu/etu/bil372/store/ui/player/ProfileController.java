package tr.edu.etu.bil372.store.ui.player;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.PlayerProfile;
import tr.edu.etu.bil372.store.model.Review;
import tr.edu.etu.bil372.store.service.SocialService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Profil (FR-12): oyun sayısı, toplam oynama, başarım puanı, arkadaş ve değerlendirme
 * sayısı (v_player_profile), altında oyuncunun değerlendirmeleri. Değerlendirme buradan
 * düzenlenir veya silinir (FR-11); yenisi ürün detayından yazılır (1 saat kuralı orada
 * gösterilir).
 */
public class ProfileController {

    private static final String RECOMMEND = "Tavsiye ediyorum";
    private static final String NOT_RECOMMEND = "Tavsiye etmiyorum";
    private static final int BODY_PREVIEW = 120;

    private final SocialService social = new SocialService();

    private record Snapshot(Optional<PlayerProfile> profile, List<Review> reviews) {
    }

    @FXML
    private Label nameLabel;
    @FXML
    private Label metaLabel;
    @FXML
    private FlowPane statsPane;
    @FXML
    private Label reviewsTitle;
    @FXML
    private Label statusLabel;
    @FXML
    private TableView<Review> reviewsTable;
    @FXML
    private TableColumn<Review, String> gameColumn;
    @FXML
    private TableColumn<Review, String> verdictColumn;
    @FXML
    private TableColumn<Review, String> bodyColumn;
    @FXML
    private TableColumn<Review, String> dateColumn;
    @FXML
    private TableColumn<Review, Review> actionColumn;

    @FXML
    private void initialize() {
        Cells.text(gameColumn, r -> r.gameTitle() == null ? "Oyun #" + r.gameId() : r.gameTitle());
        Cells.text(verdictColumn, r -> r.recommended() ? "Tavsiye ediyor" : "Tavsiye etmiyor");
        Cells.text(bodyColumn, r -> preview(r.body()));
        Cells.text(dateColumn, r -> r.createdAt() == null ? "" : Formats.date(r.createdAt().toLocalDate()));
        Cells.buttons(actionColumn, r -> List.of(
                Cells.button("Düzenle", () -> edit(r)),
                Cells.button("Sil", () -> delete(r))));
        setStatus("", false);
        reload();
    }

    private void reload() {
        Background.run("profile", () -> new Snapshot(social.profile(), social.myReviews()), this::render, null);
    }

    private void render(Snapshot s) {
        s.profile().ifPresent(p -> {
            nameLabel.setText(p.username());
            metaLabel.setText(p.country() + (p.age() == null ? "" : "  ·  " + p.age() + " yaş") + "  ·  Seviye " + p.level());
            statsPane.getChildren().setAll(
                    Cells.stat("Oyun", String.valueOf(p.gameCount())),
                    Cells.stat("Toplam oynama", Formats.minutes(p.totalPlayMinutes())),
                    Cells.stat("Başarım", Formats.count(p.achievementCount())),
                    Cells.stat("Başarım puanı", Formats.count(p.achievementPoints())),
                    Cells.stat("Arkadaş", String.valueOf(p.friendCount())),
                    Cells.stat("Değerlendirme", String.valueOf(p.reviewCount())),
                    Cells.stat("Bakiye", Formats.money(p.walletBalance())));
        });
        reviewsTitle.setText("Değerlendirmelerim · " + s.reviews().size());
        reviewsTable.setItems(FXCollections.observableArrayList(s.reviews()));
    }

    private void edit(Review r) {
        Dialog<Boolean> dialog = new Dialog<>();
        dialog.setTitle("Değerlendirmeyi düzenle");
        dialog.setHeaderText(r.gameTitle() == null ? "Oyun #" + r.gameId() : r.gameTitle());
        ComboBox<String> verdict = new ComboBox<>(FXCollections.observableArrayList(RECOMMEND, NOT_RECOMMEND));
        verdict.setValue(r.recommended() ? RECOMMEND : NOT_RECOMMEND);
        TextArea body = new TextArea(r.body() == null ? "" : r.body());
        body.setWrapText(true);
        body.setPrefRowCount(5);
        body.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= SocialService.MAX_REVIEW_LENGTH ? change : null));
        VBox content = new VBox(8, verdict, body);
        content.setPrefWidth(460);
        dialog.getDialogPane().setContent(content);
        ButtonType save = new ButtonType("Kaydet", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Vazgeç", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(save, cancel);
        dialog.setResultConverter(b -> b == save);
        if (!dialog.showAndWait().orElse(false)) {
            return;
        }
        boolean recommended = RECOMMEND.equals(verdict.getValue());
        String text = body.getText();
        runAndReload("review-update", () -> social.saveReview(r.reviewId(), r.gameId(), recommended, text),
                "Değerlendirme güncellendi.");
    }

    private void delete(Review r) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "\"" + (r.gameTitle() == null ? "Oyun #" + r.gameId() : r.gameTitle())
                        + "\" için yazdığınız değerlendirme silinsin mi? Bu geri alınamaz.");
        confirm.setHeaderText(null);
        confirm.setTitle("Değerlendirmeyi sil");
        ButtonType yes = new ButtonType("Sil", ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType("Vazgeç", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(yes, no);
        if (confirm.showAndWait().orElse(no) != yes) {
            return;
        }
        runAndReload("review-delete", () -> social.deleteReview(r.reviewId()), "Değerlendirme silindi.");
    }

    private void runAndReload(String name, SqlAction action, String successText) {
        reviewsTable.setDisable(true);
        Background.run(name, () -> {
            try {
                action.run();
                return null;
            } catch (SQLException e) {
                return DbErrors.message(e);
            } catch (IllegalArgumentException | IllegalStateException e) {
                return e.getMessage();
            }
        }, error -> {
            setStatus(error == null ? successText : error, error != null);
            reload();
        }, () -> reviewsTable.setDisable(false));
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private static String preview(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String oneLine = body.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= BODY_PREVIEW ? oneLine : oneLine.substring(0, BODY_PREVIEW) + "…";
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }
}
