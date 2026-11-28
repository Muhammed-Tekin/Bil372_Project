package tr.edu.etu.bil372.store.ui.player;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.LibraryItem;
import tr.edu.etu.bil372.store.service.LibraryService;
import tr.edu.etu.bil372.store.service.PlayService;
import tr.edu.etu.bil372.store.service.PlayService.Recorded;
import tr.edu.etu.bil372.store.service.PlayService.Running;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Kütüphane (FR-06): sahip olunan oyunlar ve DLC'ler, oynama süreleri; oyunu başlatma ve
 * bitirme. Oturum bitince tek bir record_session() çağrısıyla yazılır (PlayService).
 * Çalışan oyun ekrandan çıkınca da sürer; ekran tekrar açılınca sayaç kaldığı yerden görünür.
 * Liste bir kez yüklenir; arama ve tür filtresi bellekte uygulanır (en kalabalık
 * kütüphane ~250 ürün).
 */
public class LibraryController {

    private static final String ALL = "Hepsi";
    private static final String GAMES = "Oyunlar";
    private static final String DLCS = "DLC'ler";

    private final LibraryService library = new LibraryService();
    private final ObservableList<LibraryItem> items = FXCollections.observableArrayList();
    private final FilteredList<LibraryItem> filtered = new FilteredList<>(items);
    private Timeline ticker;

    @FXML
    private VBox root;
    @FXML
    private Label summaryLabel;
    @FXML
    private HBox nowPlayingBox;
    @FXML
    private Label nowPlayingLabel;
    @FXML
    private Button stopButton;
    @FXML
    private TextField searchField;
    @FXML
    private ComboBox<String> typeBox;
    @FXML
    private Label statusLabel;
    @FXML
    private TableView<LibraryItem> table;
    @FXML
    private TableColumn<LibraryItem, String> titleColumn;
    @FXML
    private TableColumn<LibraryItem, String> typeColumn;
    @FXML
    private TableColumn<LibraryItem, String> sourceColumn;
    @FXML
    private TableColumn<LibraryItem, String> acquiredColumn;
    @FXML
    private TableColumn<LibraryItem, String> playColumn;
    @FXML
    private TableColumn<LibraryItem, String> lastPlayedColumn;
    @FXML
    private TableColumn<LibraryItem, LibraryItem> actionColumn;

    @FXML
    private void initialize() {
        titleColumn.setCellValueFactory(c -> new SimpleStringProperty(titleText(c.getValue())));
        typeColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().typeLabel()));
        sourceColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().sourceLabel()));
        acquiredColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.dateTime(c.getValue().acquiredAt())));
        playColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().isGame() ? Formats.minutes(c.getValue().playMinutes()) : "—"));
        lastPlayedColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().isGame() ? Formats.dateTime(c.getValue().lastPlayed()) : ""));
        actionColumn.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        actionColumn.setCellFactory(col -> new PlayCell());
        table.setItems(filtered);

        typeBox.setItems(FXCollections.observableArrayList(ALL, GAMES, DLCS));
        typeBox.setValue(ALL);
        typeBox.valueProperty().addListener((obs, o, n) -> applyFilter());
        searchField.textProperty().addListener((obs, o, n) -> applyFilter());

        // Ekrandan çıkınca sayacı durdur (oyun PlayService'te çalışmaya devam eder)
        ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> updateClock()));
        ticker.setCycleCount(Animation.INDEFINITE);
        root.sceneProperty().addListener((obs, o, scene) -> {
            if (scene == null) {
                ticker.stop();
            } else if (PlayService.running().isPresent()) {
                ticker.play();
            }
        });

        setStatus("", false);
        refreshNowPlaying();
        reload();
    }

    @FXML
    private void onStop() {
        stopButton.setDisable(true);
        setStatus("Oturum kaydediliyor…", false);
        Background.run("play-stop", () -> {
            try {
                return Optional.<Recorded>of(PlayService.stop());
            } catch (SQLException e) {
                showStopError(e);
                return Optional.<Recorded>empty();
            }
        }, recorded -> recorded.ifPresent(r -> setStatus("\"" + r.title() + "\" oturumu kaydedildi: "
                + Formats.clock(r.length()) + ". Oynama süresi dakikaya yuvarlanarak toplanır.", false)),
                () -> {
                    stopButton.setDisable(false);
                    refreshNowPlaying();
                    reload();
                });
    }

    private void start(LibraryItem item) {
        setStatus("", false);
        Background.run("play-start", () -> PlayService.start(item), running -> {
            setStatus("\"" + running.title() + "\" başladı. Bitirdiğinizde \"Bitir\"e basın; oturum o zaman kaydedilir.",
                    false);
            refreshNowPlaying();
        }, null);
    }

    // ------------------------------------------------------------------

    private void reload() {
        Background.run("library-load", library::items, this::render, null);
    }

    private void render(List<LibraryItem> items) {
        this.items.setAll(items);
        long games = items.stream().filter(LibraryItem::isGame).count();
        long minutes = items.stream().mapToLong(LibraryItem::playMinutes).sum();
        summaryLabel.setText(games + " oyun · " + (items.size() - games) + " DLC · toplam "
                + Formats.minutes(minutes) + " oynandı");
        applyFilter();
    }

    private void applyFilter() {
        String type = typeBox.getValue();
        String text = normalize(searchField.getText());
        filtered.setPredicate(item ->
                (ALL.equals(type) || (GAMES.equals(type) == item.isGame()))
                        && (text.isEmpty() || normalize(item.title()).contains(text)
                            || (item.baseGameTitle() != null && normalize(item.baseGameTitle()).contains(text))));
    }

    /** Türkçe büyük/küçük harf farkını kaldırır (mağaza aramasıyla aynı kural: ı/İ → i). */
    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.strip().toLowerCase(Locale.forLanguageTag("tr")).replace('ı', 'i');
    }

    /** Oyun başlayınca veya bitince: üst çubuk, sayaç ve tablodaki "Oyna" düğmeleri. */
    private void refreshNowPlaying() {
        boolean on = PlayService.running().isPresent();
        nowPlayingBox.setVisible(on);
        nowPlayingBox.setManaged(on);
        updateClock();
        if (on && root.getScene() != null) {
            ticker.play();
        } else if (!on) {
            ticker.stop();
        }
        table.refresh();
    }

    /** Saniyede bir: yalnızca sayacın metni (tablo yeniden çizilmez). */
    private void updateClock() {
        PlayService.running().ifPresent(r ->
                nowPlayingLabel.setText("▶ " + r.title() + " oynanıyor · " + Formats.clock(r.elapsed())));
    }

    /** Bitirme hatası: oyun bu arada iade edildiyse 23503 gelir; mesajı anlaşılır yapılır. */
    private void showStopError(SQLException e) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        String message = "23503".equals(state)
                ? "Oyun artık kütüphanenizde değil (iade edilmiş olabilir); oturum kaydedilmedi."
                : DbErrors.message(e);
        Platform.runLater(() -> setStatus(message, true));
    }

    private static String titleText(LibraryItem item) {
        String title = item.title();
        if (!item.isGame() && item.baseGameTitle() != null) {
            title += "  ·  " + item.baseGameTitle();
        }
        return item.listed() ? title : title + "  (mağazada yok)";
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }

    // ------------------------------------------------------------------

    /** Oyunlarda "Oyna"; çalışan oyunda "Oynanıyor"; DLC'de boş. */
    private final class PlayCell extends TableCell<LibraryItem, LibraryItem> {
        private final Button button = new Button("Oyna");

        PlayCell() {
            button.setOnAction(e -> {
                LibraryItem item = getItem();
                if (item != null) {
                    start(item);
                }
            });
        }

        @Override
        protected void updateItem(LibraryItem item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null || !item.isGame()) {
                setGraphic(null);
                setText(null);
                return;
            }
            Optional<Running> running = PlayService.running();
            if (running.isPresent() && running.get().gameId() == item.productId()) {
                setGraphic(null);
                setText("Oynanıyor");
            } else {
                button.setDisable(running.isPresent());
                setText(null);
                setGraphic(button);
            }
        }
    }
}
