package tr.edu.etu.bil372.store.ui.player;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.FriendLibraryItem;
import tr.edu.etu.bil372.store.model.FriendRow;
import tr.edu.etu.bil372.store.model.FriendRow.Relation;
import tr.edu.etu.bil372.store.service.SocialService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Arkadaşlar (FR-09). Solda arkadaşlar ve istekler (ya da arama sonuçları), sağda seçilen
 * arkadaşın kütüphanesi (friend_library; arkadaş değilse GS005). İstek gönderme, kabul,
 * reddetme ve arkadaşlıktan çıkarma tek tablolu işlemlerdir; kimin neyi yapabileceği
 * friendships RLS politikalarındadır (yalnızca karşı taraf kabul eder).
 */
public class FriendsController {

    private final SocialService social = new SocialService();
    /** Arama sonuçları gösteriliyorsa son arama metni; arkadaş listesi gösteriliyorsa null. */
    private String lastSearch;

    @FXML
    private Label summaryLabel;
    @FXML
    private TextField searchField;
    @FXML
    private Button searchButton;
    @FXML
    private Button clearSearchButton;
    @FXML
    private Label statusLabel;
    @FXML
    private Label listTitle;
    @FXML
    private Label placeholderLabel;
    @FXML
    private TableView<FriendRow> table;
    @FXML
    private TableColumn<FriendRow, String> nameColumn;
    @FXML
    private TableColumn<FriendRow, String> countryColumn;
    @FXML
    private TableColumn<FriendRow, String> relationColumn;
    @FXML
    private TableColumn<FriendRow, String> sinceColumn;
    @FXML
    private TableColumn<FriendRow, FriendRow> actionColumn;
    @FXML
    private Label libraryTitle;
    @FXML
    private TableView<FriendLibraryItem> libraryTable;
    @FXML
    private TableColumn<FriendLibraryItem, String> libTitleColumn;
    @FXML
    private TableColumn<FriendLibraryItem, String> libTypeColumn;
    @FXML
    private TableColumn<FriendLibraryItem, String> libPlayColumn;
    @FXML
    private TableColumn<FriendLibraryItem, String> libAcquiredColumn;

    @FXML
    private void initialize() {
        Cells.text(nameColumn, FriendRow::displayName);
        Cells.text(countryColumn, f -> f.country() == null ? "" : f.country());
        Cells.text(relationColumn, f -> f.relation().label());
        Cells.text(sinceColumn, f -> f.since() == null ? "" : Formats.date(f.since().toLocalDate()));
        Cells.buttons(actionColumn, this::actionsFor);

        Cells.text(libTitleColumn, FriendLibraryItem::title);
        Cells.text(libTypeColumn, i -> i.isGame() ? "Oyun" : "DLC");
        Cells.text(libPlayColumn, i -> i.isGame() ? Formats.minutes(i.playMinutes()) : "—");
        Cells.text(libAcquiredColumn, i -> i.acquiredAt() == null ? "" : Formats.date(i.acquiredAt().toLocalDate()));

        searchField.setOnAction(e -> onSearch());
        clearSearchButton.setVisible(false);
        clearSearchButton.setManaged(false);
        setStatus("", false);
        loadFriends();
    }

    @FXML
    private void onSearch() {
        String text = searchField.getText();
        setStatus("", false);
        Background.run("player-search", () -> {
            try {
                return social.searchPlayers(text);
            } catch (IllegalArgumentException e) {
                setStatusLater(e.getMessage(), true);
                return null;
            }
        }, rows -> {
            if (rows != null) {
                lastSearch = text;
                showRows(rows, "Arama: \"" + text.strip() + "\" · " + rows.size()
                        + (rows.size() == 50 ? "+ sonuç (ilk 50)" : " sonuç"), "Bu adla aktif bir oyuncu bulunamadı.");
                clearSearchButton.setVisible(true);
                clearSearchButton.setManaged(true);
            }
        }, null);
    }

    @FXML
    private void onClearSearch() {
        searchField.clear();
        setStatus("", false);
        loadFriends();
    }

    // ------------------------------------------------------------------

    private void loadFriends() {
        lastSearch = null;
        clearSearchButton.setVisible(false);
        clearSearchButton.setManaged(false);
        Background.run("friends", social::friendships, rows -> {
            long friends = rows.stream().filter(r -> r.relation() == Relation.FRIEND).count();
            long incoming = rows.stream().filter(r -> r.relation() == Relation.INCOMING).count();
            summaryLabel.setText(friends + " arkadaş" + (incoming > 0 ? " · " + incoming + " gelen istek" : ""));
            showRows(rows, "Arkadaşlarım ve istekler",
                    "Henüz arkadaşınız yok. Yukarıdan oyuncu arayıp istek gönderebilirsiniz.");
        }, null);
    }

    /** İşlemden sonra o anki listeyi (arama ya da arkadaşlar) yeniler; durum mesajı kalır. */
    private void refresh() {
        if (lastSearch == null) {
            loadFriends();
        } else {
            String text = lastSearch;
            Background.run("player-search", () -> social.searchPlayers(text),
                    rows -> table.setItems(FXCollections.observableArrayList(rows)), null);
        }
    }

    private void showRows(List<FriendRow> rows, String title, String emptyText) {
        listTitle.setText(title);
        placeholderLabel.setText(emptyText);
        table.setItems(FXCollections.observableArrayList(rows));
    }

    private List<Button> actionsFor(FriendRow f) {
        List<Button> buttons = new ArrayList<>();
        switch (f.relation()) {
            case NONE -> buttons.add(Cells.button("İstek gönder", () -> run("friend-request",
                    () -> social.sendRequest(f.playerId()), f.displayName() + " kullanıcısına istek gönderildi.")));
            case INCOMING -> {
                buttons.add(Cells.button("Kabul et", () -> run("friend-accept",
                        () -> social.accept(f.playerId()), f.displayName() + " artık arkadaşınız.")));
                buttons.add(Cells.button("Reddet", () -> run("friend-reject",
                        () -> social.remove(f.playerId()), f.displayName() + " kullanıcısının isteği reddedildi.")));
            }
            case OUTGOING -> buttons.add(Cells.button("Geri çek", () -> run("friend-cancel",
                    () -> social.remove(f.playerId()), "İstek geri çekildi.")));
            case FRIEND -> {
                buttons.add(Cells.button("Kütüphane", () -> showLibrary(f)));
                buttons.add(Cells.button("Çıkar", () -> run("friend-remove",
                        () -> social.remove(f.playerId()), f.displayName() + " arkadaşlıktan çıkarıldı.")));
            }
        }
        return buttons;
    }

    private void showLibrary(FriendRow f) {
        libraryTitle.setText(f.displayName() + " kullanıcısının kütüphanesi");
        Background.run("friend-library", () -> social.friendLibrary(f.playerId()), items -> {
            long games = items.stream().filter(FriendLibraryItem::isGame).count();
            libraryTitle.setText(f.displayName() + " kullanıcısının kütüphanesi · " + games + " oyun, "
                    + (items.size() - games) + " DLC");
            libraryTable.setItems(FXCollections.observableArrayList(items));
        }, null);
    }

    /** Tek adımlı arkadaşlık işlemi: başarıda mesaj, hatada Türkçe hata; sonra liste yenilenir. */
    private void run(String name, SqlAction action, String successText) {
        table.setDisable(true);
        Background.run(name, () -> {
            try {
                action.run();
                return null;
            } catch (SQLException e) {
                return DbErrors.message(e);
            } catch (IllegalStateException e) {
                return e.getMessage();
            }
        }, error -> {
            setStatus(error == null ? successText : error, error != null);
            refresh();
        }, () -> table.setDisable(false));
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private void setStatusLater(String text, boolean error) {
        Platform.runLater(() -> setStatus(text, error));
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }
}
