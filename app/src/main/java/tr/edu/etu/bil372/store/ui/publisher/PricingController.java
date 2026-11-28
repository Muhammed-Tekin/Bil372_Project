package tr.edu.etu.bil372.store.ui.publisher;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.DiscountRow;
import tr.edu.etu.bil372.store.model.PublisherProduct;
import tr.edu.etu.bil372.store.service.Amounts;
import tr.edu.etu.bil372.store.service.PublisherService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Fiyat ve indirim (FR-14). Taban fiyat değişikliği tek UPDATE'tir; indirim discounts'a
 * eklenir. Tarihleri çakışan indirim veritabanındaki EXCLUDE kısıtına takılır (23P01). İndirim
 * gün bazında seçilir: bugün başlıyorsa şimdiden, değilse günün başından; bitiş seçilen günün
 * sonudur. Başlamamış indirim silinir, geçerli olan "Bitir" ile şimdi sonlandırılır; bitmiş
 * indirimler satış geçmişinin parçası olduğu için değiştirilemez.
 */
public class PricingController {

    private final PublisherService publisher = new PublisherService();
    private final ObservableList<PublisherProduct> products = FXCollections.observableArrayList();
    private final FilteredList<PublisherProduct> filtered = new FilteredList<>(products);
    private PublisherProduct selected;

    @FXML
    private TextField searchField;
    @FXML
    private TableView<PublisherProduct> table;
    @FXML
    private TableColumn<PublisherProduct, String> titleColumn;
    @FXML
    private TableColumn<PublisherProduct, String> typeColumn;
    @FXML
    private TableColumn<PublisherProduct, BigDecimal> priceColumn;
    @FXML
    private TableColumn<PublisherProduct, String> discountColumn;
    @FXML
    private VBox detail;
    @FXML
    private Label productTitle;
    @FXML
    private Label priceInfo;
    @FXML
    private TextField priceField;
    @FXML
    private Button priceButton;
    @FXML
    private TextField percentField;
    @FXML
    private DatePicker startPicker;
    @FXML
    private DatePicker endPicker;
    @FXML
    private Button discountButton;
    @FXML
    private Label discountPreview;
    @FXML
    private Label statusLabel;
    @FXML
    private TableView<DiscountRow> discountTable;
    @FXML
    private TableColumn<DiscountRow, String> dPercentColumn;
    @FXML
    private TableColumn<DiscountRow, String> dStartColumn;
    @FXML
    private TableColumn<DiscountRow, String> dEndColumn;
    @FXML
    private TableColumn<DiscountRow, String> dStatusColumn;
    @FXML
    private TableColumn<DiscountRow, DiscountRow> dActionColumn;

    @FXML
    private void initialize() {
        Cells.text(titleColumn, PublisherProduct::title);
        Cells.text(typeColumn, PublisherProduct::typeLabel);
        Cells.money(priceColumn, PublisherProduct::basePrice);
        Cells.text(discountColumn, p -> p.activeDiscountPct() > 0 ? "-%" + p.activeDiscountPct() : "");
        table.setItems(filtered);
        table.getSelectionModel().selectedItemProperty().addListener((obs, o, p) -> select(p));
        table.setOnMouseClicked(e -> setStatus("", false));
        searchField.textProperty().addListener((obs, o, n) -> {
            String text = normalize(n);
            filtered.setPredicate(p -> text.isEmpty() || normalize(p.title()).contains(text));
        });

        Cells.text(dPercentColumn, d -> "%" + d.percent());
        Cells.text(dStartColumn, d -> Formats.dateTime(d.startAt()));
        Cells.text(dEndColumn, d -> Formats.dateTime(d.endAt()));
        Cells.text(dStatusColumn, d -> d.status().label());
        Cells.buttons(dActionColumn, d -> switch (d.status()) {
            case UPCOMING -> List.of(Cells.button("Sil", () -> cancel(d, "İndirim silindi.")));
            case ACTIVE -> List.of(Cells.button("Şimdi bitir", () -> cancel(d, "İndirim sonlandırıldı.")));
            case PAST -> List.of();
        });

        startPicker.setValue(LocalDate.now());
        endPicker.setValue(LocalDate.now().plusDays(7));
        percentField.textProperty().addListener((obs, o, n) -> updatePreview());
        startPicker.valueProperty().addListener((obs, o, n) -> updatePreview());
        endPicker.valueProperty().addListener((obs, o, n) -> updatePreview());
        detail.setDisable(true);
        setStatus("", false);
        reload(null);
    }

    @FXML
    private void onSavePrice() {
        if (selected == null) {
            return;
        }
        BigDecimal price;
        try {
            price = Amounts.parse(priceField.getText(), "Yeni fiyatı yazın (ücretsiz için 0).");
        } catch (IllegalArgumentException e) {
            setStatus(e.getMessage(), true);
            return;
        }
        PublisherProduct p = selected;
        run("price-save", () -> publisher.setPrice(p.productId(), price),
                "\"" + p.title() + "\" fiyatı " + Formats.money(price) + " oldu.", p.productId());
    }

    @FXML
    private void onAddDiscount() {
        if (selected == null) {
            return;
        }
        int percent;
        try {
            percent = Integer.parseInt(percentField.getText().strip());
        } catch (NumberFormatException e) {
            setStatus("İndirim yüzdesi 1 ile 90 arasında bir tam sayı olmalı.", true);
            return;
        }
        LocalDateTime start = startOf(startPicker.getValue());
        LocalDateTime end = endPicker.getValue() == null ? null : endPicker.getValue().plusDays(1).atStartOfDay();
        PublisherProduct p = selected;
        run("discount-add", () -> publisher.addDiscount(p.productId(), percent, start, end),
                "%" + percent + " indirim eklendi.", p.productId());
    }

    // ------------------------------------------------------------------

    private void reload(Integer selectId) {
        Background.run("pricing-products", publisher::products, list -> {
            products.setAll(list);
            Integer id = selectId != null ? selectId : (selected == null ? null : selected.productId());
            if (id != null) {
                list.stream().filter(p -> p.productId() == id).findFirst().ifPresent(p -> {
                    table.getSelectionModel().select(p);
                    table.scrollTo(p);
                });
            }
        }, null);
    }

    private void select(PublisherProduct p) {
        selected = p;
        detail.setDisable(p == null);
        if (p == null) {
            productTitle.setText("Bir ürün seçin");
            priceInfo.setText("");
            discountTable.getItems().clear();
            return;
        }
        productTitle.setText(p.title() + " · " + p.typeLabel() + (p.listed() ? "" : " · mağazada değil"));
        priceInfo.setText("Taban fiyat " + Formats.money(p.basePrice())
                + (p.activeDiscountPct() > 0 ? " · şu an -%" + p.activeDiscountPct() + " indirimde, satış fiyatı "
                + Formats.money(discounted(p.basePrice(), p.activeDiscountPct())) : ""));
        priceField.clear();
        updatePreview();
        Background.run("discounts", () -> publisher.discounts(p.productId()),
                list -> discountTable.setItems(FXCollections.observableArrayList(list)), null);
    }

    private void cancel(DiscountRow d, String successText) {
        run("discount-cancel", () -> publisher.cancelDiscount(d), successText, d.productId());
    }

    /** Tek adımlı işlem; sonra liste ve seçili ürün yenilenir, durum mesajı kalır. */
    private void run(String name, SqlAction action, String successText, int productId) {
        setBusy(true);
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
            if (error == null) {
                percentField.clear();
            }
            reload(productId);
            if (selected != null && selected.productId() == productId) {
                select(selected);
            }
        }, () -> setBusy(false));
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private void updatePreview() {
        if (selected == null) {
            discountPreview.setText("");
            return;
        }
        try {
            int pct = Integer.parseInt(percentField.getText().strip());
            if (pct < 1 || pct > 90 || startPicker.getValue() == null || endPicker.getValue() == null) {
                discountPreview.setText("");
                return;
            }
            discountPreview.setText("İndirimli fiyat " + Formats.money(discounted(selected.basePrice(), pct)) + " · "
                    + Formats.dateTime(startOf(startPicker.getValue())) + " – "
                    + Formats.dateTime(endPicker.getValue().plusDays(1).atStartOfDay()));
        } catch (NumberFormatException e) {
            discountPreview.setText("");
        }
    }

    /** Bugün seçildiyse şimdi (geçmişte başlayan indirim olmasın), değilse günün başı. */
    private static LocalDateTime startOf(LocalDate date) {
        if (date == null) {
            return null;
        }
        return date.equals(LocalDate.now()) ? LocalDateTime.now().withNano(0) : date.atStartOfDay();
    }

    /** v_catalog'daki kuralla aynı: round(base * (100 - pct) / 100, 2). */
    private static BigDecimal discounted(BigDecimal base, int pct) {
        return base.multiply(BigDecimal.valueOf(100L - pct)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private void setBusy(boolean busy) {
        priceButton.setDisable(busy);
        discountButton.setDisable(busy);
        discountTable.setDisable(busy);
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }

    private static String normalize(String s) {
        return s == null ? "" : s.strip().toLowerCase(Locale.forLanguageTag("tr")).replace('ı', 'i');
    }
}
