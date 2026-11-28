package tr.edu.etu.bil372.store.ui.player;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.model.CatalogItem;
import tr.edu.etu.bil372.store.model.Genre;
import tr.edu.etu.bil372.store.repository.CatalogRepository.Filter;
import tr.edu.etu.bil372.store.repository.CatalogRepository.Page;
import tr.edu.etu.bil372.store.service.CatalogService;
import tr.edu.etu.bil372.store.ui.common.Alerts;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Mağaza (FR-02): v_catalog'da başlık, tür, fiyat aralığı, yayıncı ve indirim filtreleri;
 * sayfa başına 50 ürün. Çift tıklanan ürünün detayı aynı alanda açılır; detaydan
 * geri dönüldüğünde filtreler ve sayfa korunur.
 */
public class StoreController {

    private static final String ALL_PUBLISHERS = "Tüm yayıncılar";

    private final CatalogService catalog = new CatalogService();

    @FXML
    private VBox root;
    @FXML
    private TextField titleField;
    @FXML
    private ComboBox<Genre> genreBox;
    @FXML
    private TextField minPriceField;
    @FXML
    private TextField maxPriceField;
    @FXML
    private ComboBox<String> publisherBox;
    @FXML
    private CheckBox discountedBox;
    @FXML
    private Button searchButton;
    @FXML
    private Label errorLabel;
    @FXML
    private TableView<CatalogItem> table;
    @FXML
    private TableColumn<CatalogItem, String> titleColumn;
    @FXML
    private TableColumn<CatalogItem, String> typeColumn;
    @FXML
    private TableColumn<CatalogItem, String> genresColumn;
    @FXML
    private TableColumn<CatalogItem, String> publisherColumn;
    @FXML
    private TableColumn<CatalogItem, String> priceColumn;
    @FXML
    private TableColumn<CatalogItem, String> discountColumn;
    @FXML
    private TableColumn<CatalogItem, String> ratingColumn;
    @FXML
    private Button prevButton;
    @FXML
    private Button nextButton;
    @FXML
    private Label pageLabel;
    @FXML
    private Button detailButton;

    private Filter currentFilter = Filter.none();
    private Page currentPage;

    @FXML
    private void initialize() {
        errorLabel.setText("");
        searchButton.setDefaultButton(true);   // Enter ile arama
        setupColumns();

        table.setPlaceholder(new Label("Aramanıza uyan ürün yok."));
        table.setRowFactory(tv -> {
            TableRow<CatalogItem> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    openDetail(row.getItem().productId());
                }
            });
            return row;
        });
        detailButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());

        loadFilterOptions();
        load(Filter.none(), 0);
    }

    // ------------------------------------------------------------------ filtreler

    @FXML
    private void onSearch() {
        Filter filter = readFilter();
        if (filter != null) {
            load(filter, 0);
        }
    }

    @FXML
    private void onClear() {
        titleField.clear();
        genreBox.getSelectionModel().clearSelection();
        genreBox.setValue(null);
        minPriceField.clear();
        maxPriceField.clear();
        publisherBox.getSelectionModel().select(ALL_PUBLISHERS);
        discountedBox.setSelected(false);
        errorLabel.setText("");
        load(Filter.none(), 0);
    }

    /** Ekrandaki filtreleri okur; fiyat geçersizse hata yazar ve null döner. */
    private Filter readFilter() {
        errorLabel.setText("");
        BigDecimal min;
        BigDecimal max;
        try {
            min = parsePrice(minPriceField.getText());
            max = parsePrice(maxPriceField.getText());
        } catch (NumberFormatException e) {
            errorLabel.setText("Fiyat alanlarına sayı girin (ör. 49,99).");
            return null;
        }
        if ((min != null && min.signum() < 0) || (max != null && max.signum() < 0)) {
            errorLabel.setText("Fiyat negatif olamaz.");
            return null;
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            errorLabel.setText("En az fiyat, en çok fiyattan büyük olamaz.");
            return null;
        }
        Genre genre = genreBox.getValue();
        String publisher = publisherBox.getValue();
        return new Filter(
                titleField.getText(),
                genre == null ? null : genre.genreId(),
                min,
                max,
                ALL_PUBLISHERS.equals(publisher) ? null : publisher,
                discountedBox.isSelected());
    }

    /** Boşsa null; Türkçe ondalık virgülü de kabul eder. */
    private static BigDecimal parsePrice(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return new BigDecimal(text.trim().replace(" ", "").replace(",", "."));
    }

    private void loadFilterOptions() {
        Background.run("store-filters", () -> new Object[] {catalog.genres(), catalog.publisherNames()},
                result -> {
                    @SuppressWarnings("unchecked")
                    List<Genre> genres = (List<Genre>) result[0];
                    @SuppressWarnings("unchecked")
                    List<String> publishers = (List<String>) result[1];
                    genreBox.setItems(FXCollections.observableArrayList(genres));
                    publisherBox.getItems().setAll(ALL_PUBLISHERS);
                    publisherBox.getItems().addAll(publishers);
                    publisherBox.getSelectionModel().select(ALL_PUBLISHERS);
                }, null);
    }

    // ------------------------------------------------------------------ liste ve sayfalama

    @FXML
    private void onPrev() {
        if (currentPage != null && currentPage.pageNo() > 0) {
            load(currentFilter, currentPage.pageNo() - 1);
        }
    }

    @FXML
    private void onNext() {
        if (currentPage != null && currentPage.pageNo() + 1 < currentPage.pageCount()) {
            load(currentFilter, currentPage.pageNo() + 1);
        }
    }

    private void load(Filter filter, int pageNo) {
        setBusy(true);
        Background.run("store-search", () -> catalog.search(filter, pageNo), page -> {
            currentFilter = filter;
            currentPage = page;
            table.setItems(FXCollections.observableArrayList(page.items()));
            table.scrollTo(0);
            pageLabel.setText(String.format("Sayfa %d / %d · %,d ürün",
                    page.pageNo() + 1, page.pageCount(), page.totalCount()).replace(',', '.'));
            prevButton.setDisable(page.pageNo() == 0);
            nextButton.setDisable(page.pageNo() + 1 >= page.pageCount());
        }, () -> setBusy(false));
    }

    private void setBusy(boolean busy) {
        searchButton.setDisable(busy);
        if (busy) {
            prevButton.setDisable(true);
            nextButton.setDisable(true);
            pageLabel.setText("Yükleniyor…");
        }
    }

    private void setupColumns() {
        titleColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().title()));
        typeColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().typeLabel()));
        genresColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().genres() == null ? "" : c.getValue().genres()));
        publisherColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().publisherName()));
        priceColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().currentPrice().signum() == 0 ? "Ücretsiz" : Formats.money(c.getValue().currentPrice())));
        discountColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().isDiscounted() ? "-%" + c.getValue().discountPct() : ""));
        ratingColumn.setCellValueFactory(c -> new SimpleStringProperty(ratingText(c.getValue())));
    }

    static String ratingText(CatalogItem item) {
        if (item.reviewCount() == 0 || item.recommendRatio() == null) {
            return "—";
        }
        return Formats.ratioPercent(item.recommendRatio()) + " olumlu (" + item.reviewCount() + ")";
    }

    // ------------------------------------------------------------------ ürün detayı

    @FXML
    private void onDetail() {
        CatalogItem selected = table.getSelectionModel().getSelectedItem();
        if (selected != null) {
            openDetail(selected.productId());
        }
    }

    /**
     * Detay ekranını mağazanın yerine (ana menünün orta alanına) koyar. Geri dönüşte aynı
     * mağaza düğümü geri konduğu için filtreler ve sayfa kaybolmaz.
     */
    private void openDetail(int productId) {
        if (!(root.getParent() instanceof BorderPane host)) {
            return;
        }
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/player/product.fxml"));
            Parent detail = loader.load();
            ProductController controller = loader.getController();
            controller.show(productId, () -> host.setCenter(root));
            host.setCenter(detail);
        } catch (IOException | RuntimeException e) {
            Alerts.error(e);
        }
    }
}
