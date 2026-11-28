package tr.edu.etu.bil372.store.ui.player;

import java.math.BigDecimal;
import java.util.List;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import tr.edu.etu.bil372.store.model.AchievementGame;
import tr.edu.etu.bil372.store.model.PlayerAchievement;
import tr.edu.etu.bil372.store.service.LibraryService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Başarımlarım (FR-07). Solda kütüphanedeki oyunlar ve ilerleme, sağda seçilen oyunun
 * açılan ve açılmayan başarımları nadirlik yüzdesiyle (v_achievement_stats, S-11).
 * Oyuncu başarım açamaz; başarımlar oyunun kendisinden gelir (veri üretiminde yüklenir).
 */
public class AchievementsController {

    private final LibraryService library = new LibraryService();
    private final ObservableList<AchievementGame> games = FXCollections.observableArrayList();
    private final FilteredList<AchievementGame> filtered = new FilteredList<>(games);

    @FXML
    private Label summaryLabel;
    @FXML
    private CheckBox onlyStartedBox;
    @FXML
    private TableView<AchievementGame> gamesTable;
    @FXML
    private TableColumn<AchievementGame, String> gameTitleColumn;
    @FXML
    private TableColumn<AchievementGame, String> gameProgressColumn;
    @FXML
    private TableColumn<AchievementGame, String> gamePointsColumn;
    @FXML
    private Label gameTitle;
    @FXML
    private TableView<PlayerAchievement> achievementsTable;
    @FXML
    private TableColumn<PlayerAchievement, String> statusColumn;
    @FXML
    private TableColumn<PlayerAchievement, String> nameColumn;
    @FXML
    private TableColumn<PlayerAchievement, String> descriptionColumn;
    @FXML
    private TableColumn<PlayerAchievement, String> pointsColumn;
    @FXML
    private TableColumn<PlayerAchievement, String> unlockedColumn;
    @FXML
    private TableColumn<PlayerAchievement, BigDecimal> rarityColumn;

    @FXML
    private void initialize() {
        Cells.text(gameTitleColumn, AchievementGame::title);
        Cells.text(gameProgressColumn, AchievementGame::progressLabel);
        Cells.text(gamePointsColumn, g -> g.earnedPoints() + " / " + g.totalPoints());
        gamesTable.setItems(filtered);
        gamesTable.getSelectionModel().selectedItemProperty().addListener((obs, o, game) -> loadAchievements(game));

        Cells.text(statusColumn, a -> a.unlocked() ? "✓" : "");
        Cells.text(nameColumn, PlayerAchievement::name);
        Cells.text(descriptionColumn, a -> a.description() == null ? "" : a.description());
        Cells.text(pointsColumn, a -> String.valueOf(a.points()));
        Cells.text(unlockedColumn, a -> a.unlocked() ? Formats.dateTime(a.unlockedAt()) : "Açılmadı");
        Cells.percent(rarityColumn, PlayerAchievement::unlockPct);
        achievementsTable.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(PlayerAchievement a, boolean empty) {
                super.updateItem(a, empty);
                getStyleClass().remove("locked-row");
                if (!empty && a != null && !a.unlocked()) {
                    getStyleClass().add("locked-row");
                }
            }
        });

        onlyStartedBox.selectedProperty().addListener((obs, o, n) ->
                filtered.setPredicate(n ? g -> g.unlocked() > 0 : g -> true));

        Background.run("achievement-games", library::achievementGames, this::render, null);
    }

    private void render(List<AchievementGame> list) {
        games.setAll(list);
        int unlocked = list.stream().mapToInt(AchievementGame::unlocked).sum();
        int total = list.stream().mapToInt(AchievementGame::total).sum();
        int points = list.stream().mapToInt(AchievementGame::earnedPoints).sum();
        summaryLabel.setText(unlocked + " / " + total + " başarım · " + points + " puan · " + list.size() + " oyun");
        // İlk olarak en çok başarım açılan oyunu seç
        list.stream()
                .max((a, b) -> Integer.compare(a.unlocked(), b.unlocked()))
                .ifPresent(g -> {
                    gamesTable.getSelectionModel().select(g);
                    gamesTable.scrollTo(g);
                });
    }

    private void loadAchievements(AchievementGame game) {
        if (game == null) {
            gameTitle.setText("Bir oyun seçin");
            achievementsTable.getItems().clear();
            return;
        }
        gameTitle.setText(game.title() + " · " + game.progressLabel() + " açıldı");
        Background.run("achievements", () -> library.achievements(game.gameId()),
                list -> achievementsTable.setItems(FXCollections.observableArrayList(list)), null);
    }
}
