package tr.edu.etu.bil372.store.ui.player;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.model.WishlistItem;
import tr.edu.etu.bil372.store.service.Cart;
import tr.edu.etu.bil372.store.service.SocialService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * İstek listesi (FR-10): ürünler güncel fiyat ve indirimiyle; "Yalnızca indirimdekiler"
 * listedeki ürünlerden indirime girenleri gösterir. Satırdan sepete eklenir ya da listeden
 * çıkarılır; çift tıklayınca ürün detayı açılır. Mağazadan kaldırılmış ürünlerin adı
 * oyuncuya görünmez (products okunamaz); yalnızca listeden çıkarılabilir.
 */
public class WishlistController {

    private final SocialService social = new SocialService();
    private final ObservableList<WishlistItem> items = FXCollections.observableArrayList();
    private final FilteredList<WishlistItem> filtered = new FilteredList<>(items);

    @FXML
    private VBox root;
    @FXML
    private Label summaryLabel;
    @FXML
    private CheckBox onlyDiscountedBox;
    @FXML
    private Label statusLabel;
    @FXML
    private TableView<WishlistItem> table;
    @FXML
    private TableColumn<WishlistItem, String> titleColumn;
    @FXML
    private TableColumn<WishlistItem, String> typeColumn;
    @FXML
    private TableColumn<WishlistItem, BigDecimal> priceColumn;
    @FXML
    private TableColumn<WishlistItem, String> discountColumn;
    @FXML
    private TableColumn<WishlistItem, String> addedColumn;
    @FXML
    private TableColumn<WishlistItem, WishlistItem> actionColumn;

    @FXML
    private void initialize() {
        Cells.text(titleColumn, w -> w.available() ? w.item().title() : "Mağazadan kaldırılmış ürün (#" + w.productId() + ")");
        Cells.text(typeColumn, w -> w.available() ? w.item().typeLabel() : "");
        Cells.money(priceColumn, w -> w.available() ? w.item().currentPrice() : null);
        Cells.text(discountColumn, this::discountText);
        Cells.text(addedColumn, w -> w.addedAt() == null ? "" : Formats.date(w.addedAt().toLocalDate()));
        Cells.buttons(actionColumn, this::actionsFor);
        table.setItems(filtered);
        table.setRowFactory(tv -> {
            TableRow<WishlistItem> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty() && row.getItem().available()) {
                    ProductController.open(root, row.getItem().productId(), "İstek listesine dön");
                }
            });
            return row;
        });
        onlyDiscountedBox.selectedProperty().addListener((obs, o, n) ->
                filtered.setPredicate(n ? WishlistItem::discounted : w -> true));
        setStatus("", false);
        reload();
    }

    private void reload() {
        Background.run("wishlist", social::wishlist, list -> {
            items.setAll(list);
            long discounted = list.stream().filter(WishlistItem::discounted).count();
            summaryLabel.setText(list.size() + " ürün" + (discounted > 0 ? " · " + discounted + " tanesi indirimde" : ""));
            table.refresh();
        }, null);
    }

    private String discountText(WishlistItem w) {
        if (!w.discounted()) {
            return "";
        }
        String text = "-%" + w.item().discountPct() + " (" + Formats.money(w.item().basePrice()) + " yerine)";
        return w.item().discountEndsAt() == null ? text
                : text + " · " + Formats.date(w.item().discountEndsAt().toLocalDate()) + "'e kadar";
    }

    private List<Button> actionsFor(WishlistItem w) {
        List<Button> buttons = new ArrayList<>();
        if (w.available()) {
            boolean inCart = Cart.containsForSelf(w.productId());
            Button cart = Cells.button(inCart ? "Sepette" : "Sepete ekle", () -> {
                Cart.addForSelf(w.item());
                setStatus("\"" + w.item().title() + "\" sepete eklendi. Satın almak için Sepet'e gidin.", false);
                table.refresh();
            });
            cart.setDisable(inCart);
            buttons.add(cart);
        }
        buttons.add(Cells.button("Çıkar", () -> remove(w)));
        return buttons;
    }

    private void remove(WishlistItem w) {
        table.setDisable(true);
        Background.run("wishlist-remove", () -> {
            social.removeFromWishlist(w.productId());
            return null;
        }, done -> {
            setStatus((w.available() ? "\"" + w.item().title() + "\"" : "Ürün") + " istek listesinden çıkarıldı.", false);
            reload();
        }, () -> table.setDisable(false));
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }
}
