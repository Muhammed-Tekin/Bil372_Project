package tr.edu.etu.bil372.store.ui.player;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.util.StringConverter;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.CartLine;
import tr.edu.etu.bil372.store.model.CatalogItem;
import tr.edu.etu.bil372.store.model.Friend;
import tr.edu.etu.bil372.store.service.Cart;
import tr.edu.etu.bil372.store.service.PurchaseService;
import tr.edu.etu.bil372.store.service.PurchaseService.CheckoutException;
import tr.edu.etu.bil372.store.service.PurchaseService.Receipt;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Sepet (FR-04). Satırlar bellekteki Cart'tan gelir; fiyatlar ve bakiye her açılışta
 * veritabanından yenilenir. "Satın al" sepetin tamamını tek transaction'da alır
 * (PurchaseService.checkout); bir satır reddedilirse hiçbir şey satın alınmaz ve hangi
 * satırın neden reddedildiği gösterilir (demo adım 5–6).
 */
public class CartController {

    /** Tablodaki bir satır: sepetteki sırası, satır ve ürünün güncel hali (satışta değilse boş). */
    private record Row(int index, CartLine line, Optional<CatalogItem> current) {
    }

    /** Arka planda yüklenen ekran verisi. */
    private record Snapshot(int selfId, List<CartLine> lines, List<Optional<CatalogItem>> current,
                            BigDecimal balance, List<Friend> friends) {
    }

    /** Satın almanın sonucu: başarılıysa fiş, reddedildiyse neden. */
    private record Outcome(Receipt receipt, CheckoutException failure) {
    }

    private final PurchaseService purchase = new PurchaseService();
    private List<Friend> recipients = List.of();

    @FXML
    private TableView<Row> table;
    @FXML
    private TableColumn<Row, String> titleColumn;
    @FXML
    private TableColumn<Row, String> typeColumn;
    @FXML
    private TableColumn<Row, Row> recipientColumn;
    @FXML
    private TableColumn<Row, String> priceColumn;
    @FXML
    private TableColumn<Row, Row> removeColumn;
    @FXML
    private Label balanceLabel;
    @FXML
    private Label totalLabel;
    @FXML
    private Label statusLabel;
    @FXML
    private Button checkoutButton;
    @FXML
    private Button clearButton;
    @FXML
    private Button refreshButton;

    @FXML
    private void initialize() {
        titleColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().line().item().title()));
        typeColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().line().item().typeLabel()));
        priceColumn.setCellValueFactory(c -> new SimpleStringProperty(priceText(c.getValue())));
        recipientColumn.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        recipientColumn.setCellFactory(col -> new RecipientCell());
        removeColumn.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        removeColumn.setCellFactory(col -> new RemoveCell());
        setStatus("", false);
        reload();
    }

    @FXML
    private void onRefresh() {
        setStatus("", false);
        reload();
    }

    @FXML
    private void onClear() {
        Cart.clear();
        setStatus("", false);
        reload();
    }

    @FXML
    private void onCheckout() {
        List<CartLine> lines = Cart.lines();
        if (lines.isEmpty()) {
            setStatus("Sepetiniz boş.", true);
            return;
        }
        setBusy(true);
        setStatus("Satın alınıyor…", false);
        Background.run("checkout", () -> {
            try {
                return new Outcome(purchase.checkout(lines), null);
            } catch (CheckoutException e) {
                return new Outcome(null, e);
            }
        }, outcome -> {
            if (outcome.receipt() != null) {
                Receipt r = outcome.receipt();
                Cart.clear();
                setStatus("Satın alma tamamlandı: " + r.itemCount() + " ürün, toplam " + Formats.money(r.total())
                        + ". Ürünler kütüphaneye eklendi. Yeni bakiye: " + Formats.money(r.newBalance()) + ".", false);
            } else {
                CheckoutException e = outcome.failure();
                CartLine line = e.line();
                setStatus("\"" + line.item().title() + "\" (" + line.recipientName() + "): "
                        + DbErrors.message(e) + " Sepetteki hiçbir ürün satın alınmadı, bakiyeniz değişmedi."
                        + " Bu ürünü sepetten çıkarıp tekrar deneyin.", true);
                selectLine(line);
            }
            reload();
        }, () -> setBusy(false));
    }

    // ------------------------------------------------------------------

    private void reload() {
        setBusy(true);
        Background.run("cart-load", () -> {
            List<CartLine> lines = Cart.lines();
            return new Snapshot(Session.current().userId(), lines, purchase.currentItems(lines),
                    purchase.balance(), purchase.friends());
        }, this::render, () -> setBusy(false));
    }

    private void render(Snapshot s) {
        List<Friend> options = new ArrayList<>();
        options.add(new Friend(s.selfId(), Cart.SELF_LABEL));
        options.addAll(s.friends());
        recipients = options;

        List<Row> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < s.lines().size(); i++) {
            Row row = new Row(i, s.lines().get(i), s.current().get(i));
            rows.add(row);
            if (row.current().isPresent()) {
                total = total.add(row.current().get().currentPrice());
            }
        }
        table.setItems(FXCollections.observableArrayList(rows));
        totalLabel.setText(Formats.money(total));
        balanceLabel.setText(Formats.money(s.balance()));
        if (total.compareTo(s.balance()) > 0 && statusLabel.getText().isEmpty()) {
            setStatus("Toplam bakiyenizden fazla; satın alma reddedilecek. Cüzdan ekranından bakiye yükleyebilirsiniz.", true);
        }
    }

    private void selectLine(CartLine line) {
        for (Row row : table.getItems()) {
            if (row.line().equals(line)) {
                table.getSelectionModel().select(row);
                table.scrollTo(row);
                return;
            }
        }
    }

    private static String priceText(Row row) {
        if (row.current().isEmpty()) {
            return "Satışta değil";
        }
        CatalogItem item = row.current().get();
        String price = Formats.money(item.currentPrice());
        return item.isDiscounted() ? price + " (-%" + item.discountPct() + ")" : price;
    }

    private void setBusy(boolean busy) {
        checkoutButton.setDisable(busy);
        clearButton.setDisable(busy);
        refreshButton.setDisable(busy);
        table.setDisable(busy);
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }

    // ------------------------------------------------------------------

    /** Alıcı seçimi: "Kendim" veya kabul edilmiş bir arkadaş (hediye, BR-16). */
    private final class RecipientCell extends TableCell<Row, Row> {
        private final ComboBox<Friend> box = new ComboBox<>();

        RecipientCell() {
            box.setMaxWidth(Double.MAX_VALUE);
            box.setConverter(new StringConverter<>() {
                @Override
                public String toString(Friend f) {
                    return f == null ? "" : f.username();
                }

                @Override
                public Friend fromString(String s) {
                    return null;
                }
            });
            box.setOnAction(e -> {
                Row row = getItem();
                Friend chosen = box.getValue();
                if (row == null || chosen == null || chosen.playerId() == row.line().recipientId()) {
                    return;
                }
                int productId = row.line().item().productId();
                if (Cart.contains(productId, chosen.playerId())) {
                    setStatus("Bu ürün " + chosen.username() + " için zaten sepette.", true);
                    box.setValue(find(row.line().recipientId()));
                    return;
                }
                Cart.replace(row.index(), row.line().withRecipient(chosen.playerId(), chosen.username()));
                setStatus("", false);
                reload();
            });
        }

        @Override
        protected void updateItem(Row row, boolean empty) {
            super.updateItem(row, empty);
            if (empty || row == null) {
                setGraphic(null);
                return;
            }
            box.setItems(FXCollections.observableArrayList(recipients));
            box.setValue(find(row.line().recipientId()));
            setGraphic(box);
        }

        private Friend find(int playerId) {
            return recipients.stream().filter(f -> f.playerId() == playerId).findFirst().orElse(null);
        }
    }

    /** Satırı sepetten çıkarır. */
    private final class RemoveCell extends TableCell<Row, Row> {
        private final Button button = new Button("Çıkar");

        RemoveCell() {
            button.setOnAction(e -> {
                Row row = getItem();
                if (row != null) {
                    Cart.remove(row.index());
                    setStatus("", false);
                    reload();
                }
            });
        }

        @Override
        protected void updateItem(Row row, boolean empty) {
            super.updateItem(row, empty);
            setGraphic(empty || row == null ? null : button);
        }
    }
}
