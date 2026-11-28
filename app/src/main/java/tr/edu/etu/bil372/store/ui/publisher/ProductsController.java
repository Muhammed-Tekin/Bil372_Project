package tr.edu.etu.bil372.store.ui.publisher;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.Genre;
import tr.edu.etu.bil372.store.model.ProductDraft;
import tr.edu.etu.bil372.store.model.PublisherProduct;
import tr.edu.etu.bil372.store.service.Amounts;
import tr.edu.etu.bil372.store.service.PublisherService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Ürünlerim (FR-13): yayıncının oyun ve DLC'leri; ekleme, düzenleme, mağazadan kaldırma
 * ("Mağazada" işaretini kaldırmak; ürün silinmez, satış geçmişi korunur). Ürün ekleme ve
 * düzenleme tek transaction'dır (products + games/dlcs + türler + diller). Fiyat yeni
 * üründe buradan, sonra "Fiyat ve indirim" ekranından değiştirilir (FR-14).
 */
public class ProductsController {

    private final PublisherService publisher = new PublisherService();
    private final ObservableList<PublisherProduct> products = FXCollections.observableArrayList();
    private final FilteredList<PublisherProduct> filtered = new FilteredList<>(products);

    /** Formdaki ürün: düzenlenen ürünün id'si (yeni üründe null) ve tipi. */
    private Integer editingId;
    private String editingType;
    private BigDecimal editingPrice;

    @FXML
    private Label summaryLabel;
    @FXML
    private TextField searchField;
    @FXML
    private CheckBox onlyUnlistedBox;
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
    private TableColumn<PublisherProduct, String> listedColumn;
    @FXML
    private TableColumn<PublisherProduct, String> releaseColumn;
    @FXML
    private VBox form;
    @FXML
    private Label formTitle;
    @FXML
    private Label formHint;
    @FXML
    private TextField titleField;
    @FXML
    private Label baseGameLabel;
    @FXML
    private ComboBox<PublisherProduct> baseGameBox;
    @FXML
    private TextField priceField;
    @FXML
    private DatePicker releasePicker;
    @FXML
    private ComboBox<Integer> ageBox;
    @FXML
    private CheckBox listedBox;
    @FXML
    private TextArea descriptionArea;
    @FXML
    private VBox gameFields;
    @FXML
    private TextField developerField;
    @FXML
    private TextField ramField;
    @FXML
    private TextField storageField;
    @FXML
    private TextField languagesField;
    @FXML
    private FlowPane genresPane;
    @FXML
    private Label statusLabel;
    @FXML
    private Button saveButton;
    @FXML
    private Button cancelButton;

    @FXML
    private void initialize() {
        Cells.text(titleColumn, p -> p.isGame() ? p.title() : p.title() + "  ·  " + nz(p.baseGameTitle()));
        Cells.text(typeColumn, PublisherProduct::typeLabel);
        Cells.money(priceColumn, PublisherProduct::basePrice);
        Cells.text(discountColumn, p -> p.activeDiscountPct() > 0 ? "-%" + p.activeDiscountPct() : "");
        Cells.text(listedColumn, p -> p.listed() ? "Evet" : "Hayır");
        Cells.text(releaseColumn, p -> Formats.date(p.releaseDate()));
        table.setItems(filtered);
        // Seçim değişince form dolar; durum mesajı yalnızca kullanıcı tıklayınca silinir
        // (kaydettikten sonra liste yenilenip ürün yeniden seçildiğinde "kaydedildi" kalır)
        table.getSelectionModel().selectedItemProperty().addListener((obs, o, p) -> {
            if (p != null) {
                edit(p);
            }
        });
        table.setOnMouseClicked(e -> setStatus("", false));
        searchField.textProperty().addListener((obs, o, n) -> applyFilter());
        onlyUnlistedBox.selectedProperty().addListener((obs, o, n) -> applyFilter());

        ageBox.setItems(FXCollections.observableArrayList(PublisherService.AGE_RATINGS));
        showForm(false);
        setStatus("", false);
        Background.run("publisher-genres", publisher::genres, this::renderGenres, null);
        reload(null);
    }

    @FXML
    private void onNewGame() {
        startNew("GAME");
    }

    @FXML
    private void onNewDlc() {
        if (products.stream().noneMatch(PublisherProduct::isGame)) {
            setStatus("DLC eklemek için önce bir oyununuz olmalı.", true);
            showForm(true);
            return;
        }
        startNew("DLC");
    }

    @FXML
    private void onCancel() {
        table.getSelectionModel().clearSelection();
        showForm(false);
        setStatus("", false);
    }

    @FXML
    private void onSave() {
        ProductDraft draft;
        try {
            draft = readForm();
        } catch (IllegalArgumentException e) {
            setStatus(e.getMessage(), true);
            return;
        }
        boolean isNew = draft.isNew();
        setBusy(true);
        setStatus("Kaydediliyor…", false);
        Background.run("product-save", () -> {
            try {
                return new SaveResult(publisher.save(draft), null);
            } catch (SQLException e) {
                return new SaveResult(null, DbErrors.message(e));
            } catch (IllegalArgumentException e) {
                return new SaveResult(null, e.getMessage());
            }
        }, result -> {
            if (result.error() != null) {
                setStatus(result.error(), true);
                return;
            }
            setStatus("\"" + draft.title().strip() + "\" " + (isNew ? "eklendi." : "kaydedildi."), false);
            reload(result.productId());
        }, () -> setBusy(false));
    }

    private record SaveResult(Integer productId, String error) {
    }

    // ------------------------------------------------------------------

    /** Listeyi yükler; selectId verilmişse o ürünü seçer (formu yeniden doldurur). */
    private void reload(Integer selectId) {
        Background.run("publisher-products", publisher::products, list -> {
            products.setAll(list);
            long listed = list.stream().filter(PublisherProduct::listed).count();
            long games = list.stream().filter(PublisherProduct::isGame).count();
            summaryLabel.setText(games + " oyun · " + (list.size() - games) + " DLC · " + listed + " tanesi mağazada");
            baseGameBox.setItems(FXCollections.observableArrayList(
                    list.stream().filter(PublisherProduct::isGame).toList()));
            if (selectId != null) {
                list.stream().filter(p -> p.productId() == selectId).findFirst().ifPresent(p -> {
                    table.getSelectionModel().select(p);
                    table.scrollTo(p);
                });
            }
        }, null);
    }

    private void applyFilter() {
        String text = normalize(searchField.getText());
        boolean onlyUnlisted = onlyUnlistedBox.isSelected();
        filtered.setPredicate(p -> (!onlyUnlisted || !p.listed())
                && (text.isEmpty() || normalize(p.title()).contains(text)));
    }

    private void renderGenres(List<Genre> genres) {
        genresPane.getChildren().clear();
        for (Genre g : genres) {
            CheckBox box = new CheckBox(g.name());
            box.setUserData(g.genreId());
            genresPane.getChildren().add(box);
        }
    }

    private void startNew(String type) {
        table.getSelectionModel().clearSelection();
        editingId = null;
        editingType = type;
        editingPrice = null;
        boolean game = "GAME".equals(type);
        formTitle.setText(game ? "Yeni oyun" : "Yeni DLC");
        formHint.setText(game ? "Kaydedince oyun, türleri ve dilleri tek seferde eklenir."
                : "DLC yalnızca kendi oyunlarınızdan birine eklenebilir.");
        titleField.clear();
        descriptionArea.clear();
        priceField.clear();
        priceField.setDisable(false);
        priceField.setPromptText("ör. 249,90");
        releasePicker.setValue(LocalDate.now());
        ageBox.setValue(12);
        listedBox.setSelected(true);
        baseGameBox.setValue(null);
        baseGameBox.setDisable(false);
        developerField.clear();
        ramField.setText("8");
        storageField.setText("50");
        languagesField.setText("tr, en");
        selectGenres(List.of());
        showTypeFields(game, true);
        showForm(true);
        setStatus("", false);
        titleField.requestFocus();
    }

    private void edit(PublisherProduct p) {
        Background.run("product-draft", () -> publisher.draft(p.productId()), found -> found.ifPresent(d -> {
            editingId = d.productId();
            editingType = d.productType();
            editingPrice = d.basePrice();
            formTitle.setText(d.title() + " · " + (d.isGame() ? "oyun" : "DLC"));
            titleField.setText(d.title());
            descriptionArea.setText(nz(d.description()));
            priceField.setText(Formats.money(d.basePrice()));
            priceField.setDisable(true);
            releasePicker.setValue(d.releaseDate());
            ageBox.setValue(d.ageRating());
            listedBox.setSelected(d.listed());
            baseGameBox.setValue(null);
            baseGameBox.setDisable(true);
            products.stream().filter(x -> d.baseGameId() != null && x.productId() == d.baseGameId())
                    .findFirst().ifPresent(baseGameBox::setValue);
            developerField.setText(nz(d.developer()));
            ramField.setText(d.isGame() ? String.valueOf(d.minRamGb()) : "");
            storageField.setText(d.isGame() ? String.valueOf(d.storageGb()) : "");
            languagesField.setText(String.join(", ", d.languages()));
            selectGenres(d.genreIds());
            showTypeFields(d.isGame(), false);
            showForm(true);
            formHint.setText("Fiyat ve indirim \"Fiyat ve indirim\" ekranından değiştirilir. Ürünü mağazadan kaldırmak "
                    + "için \"Mağazada satışta\" işaretini kaldırıp kaydedin; ürün silinmez, satın alanların "
                    + "kütüphanesinde kalır." + (d.isGame() ? "" : " DLC'nin ana oyunu sonradan değiştirilemez."));
        }), null);
    }

    /** Formu okur; sayı alanları geçersizse IllegalArgumentException (mesajı gösterilir). */
    private ProductDraft readForm() {
        if (editingType == null) {
            throw new IllegalArgumentException("Önce bir ürün seçin ya da yeni ürün ekleyin.");
        }
        boolean game = "GAME".equals(editingType);
        BigDecimal price = editingId == null ? Amounts.parse(priceField.getText(), "Fiyatı yazın (ücretsiz için 0).")
                : editingPrice;
        Integer baseGameId = null;
        if (!game && editingId == null) {
            PublisherProduct base = baseGameBox.getValue();
            baseGameId = base == null ? null : base.productId();
        }
        int ram = game ? parseInt(ramField.getText(), "En az RAM") : 0;
        int storage = game ? parseInt(storageField.getText(), "Depolama") : 0;
        List<Integer> genreIds = new ArrayList<>();
        for (Node n : genresPane.getChildren()) {
            if (n instanceof CheckBox box && box.isSelected()) {
                genreIds.add((Integer) box.getUserData());
            }
        }
        Integer age = ageBox.getValue();
        return new ProductDraft(editingId, editingType, titleField.getText(), descriptionArea.getText(), price,
                releasePicker.getValue(), age == null ? 0 : age, listedBox.isSelected(), baseGameId,
                developerField.getText(), ram, storage, genreIds, List.of(nz(languagesField.getText())));
    }

    private static int parseInt(String text, String field) {
        try {
            return Integer.parseInt(text == null ? "" : text.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " tam sayı olmalı.");
        }
    }

    private void selectGenres(List<Integer> ids) {
        for (Node n : genresPane.getChildren()) {
            if (n instanceof CheckBox box) {
                box.setSelected(ids.contains((Integer) box.getUserData()));
            }
        }
    }

    private void showTypeFields(boolean game, boolean isNew) {
        gameFields.setVisible(game);
        gameFields.setManaged(game);
        boolean showBase = !game;
        baseGameLabel.setVisible(showBase);
        baseGameLabel.setManaged(showBase);
        baseGameBox.setVisible(showBase);
        baseGameBox.setManaged(showBase);
        baseGameBox.setDisable(!isNew);
    }

    private void showForm(boolean visible) {
        form.setDisable(!visible);
        if (!visible) {
            editingId = null;
            editingType = null;
            formTitle.setText("Bir ürün seçin ya da yeni ürün ekleyin");
            formHint.setText("");
        }
    }

    private void setBusy(boolean busy) {
        saveButton.setDisable(busy);
        cancelButton.setDisable(busy);
        table.setDisable(busy);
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

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
