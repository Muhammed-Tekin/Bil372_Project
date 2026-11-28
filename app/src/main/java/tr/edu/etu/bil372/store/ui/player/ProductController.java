package tr.edu.etu.bil372.store.ui.player;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.AchievementStat;
import tr.edu.etu.bil372.store.model.CatalogItem;
import tr.edu.etu.bil372.store.model.ProductReview;
import tr.edu.etu.bil372.store.model.Review;
import tr.edu.etu.bil372.store.service.Cart;
import tr.edu.etu.bil372.store.service.CatalogService;
import tr.edu.etu.bil372.store.service.CatalogService.ProductDetail;
import tr.edu.etu.bil372.store.service.SocialService;
import tr.edu.etu.bil372.store.ui.common.Alerts;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Ürün detayı (FR-03): güncel fiyat ve indirim, DLC'ler, başarımlar (açılma oranıyla)
 * ve son değerlendirmeler. DLC'de başarım ve değerlendirmeler ana oyuna aittir.
 * Mağazadan ya da istek listesinden açılır ({@link #open}); geri düğmesi o ekranı aynı
 * haliyle geri getirir. Oyuncu buradan ürünü istek listesine ekler (FR-10) ve oyuna sahipse
 * değerlendirmesini yazar, düzenler veya siler (FR-11; 1 saat kuralı trigger'da, GS009).
 */
public class ProductController {

    private static final String RECOMMEND = "Tavsiye ediyorum";
    private static final String NOT_RECOMMEND = "Tavsiye etmiyorum";
    /** Değerlendirme için gereken toplam oynama (BR-04b; trigger aynı kuralı uygular). */
    private static final long REVIEW_MIN_MINUTES = 60;

    private final CatalogService catalog = new CatalogService();
    private final SocialService social = new SocialService();

    @FXML
    private ScrollPane root;
    @FXML
    private VBox content;
    @FXML
    private Label loadingLabel;
    @FXML
    private Label titleLabel;
    @FXML
    private Label metaLabel;
    @FXML
    private Label genresLabel;
    @FXML
    private TextFlow priceFlow;
    @FXML
    private Label discountLabel;
    @FXML
    private Label ownedLabel;
    @FXML
    private Button backButton;
    @FXML
    private Button wishlistButton;
    @FXML
    private Button cartButton;
    @FXML
    private Label cartNote;
    @FXML
    private HBox dlcInfoBox;
    @FXML
    private Label dlcInfoLabel;
    @FXML
    private Hyperlink baseGameLink;
    @FXML
    private Label descriptionLabel;
    @FXML
    private VBox dlcSection;
    @FXML
    private TableView<CatalogItem> dlcTable;
    @FXML
    private TableColumn<CatalogItem, String> dlcTitleColumn;
    @FXML
    private TableColumn<CatalogItem, String> dlcPriceColumn;
    @FXML
    private TableColumn<CatalogItem, String> dlcDiscountColumn;
    @FXML
    private Label achievementsTitle;
    @FXML
    private TableView<AchievementStat> achievementTable;
    @FXML
    private TableColumn<AchievementStat, String> achNameColumn;
    @FXML
    private TableColumn<AchievementStat, String> achDescriptionColumn;
    @FXML
    private TableColumn<AchievementStat, String> achPointsColumn;
    @FXML
    private TableColumn<AchievementStat, String> achRarityColumn;
    @FXML
    private VBox myReviewBox;
    @FXML
    private Label myReviewTitle;
    @FXML
    private Label myReviewInfo;
    @FXML
    private ComboBox<String> recommendBox;
    @FXML
    private TextArea reviewArea;
    @FXML
    private Button saveReviewButton;
    @FXML
    private Button deleteReviewButton;
    @FXML
    private Label reviewStatus;
    @FXML
    private Label reviewSummaryLabel;
    @FXML
    private VBox reviewsBox;

    private Runnable onBack = () -> { };
    private ProductDetail detail;

    @FXML
    private void initialize() {
        dlcTitleColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().title()));
        dlcPriceColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.money(c.getValue().currentPrice())));
        dlcDiscountColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().isDiscounted() ? "-%" + c.getValue().discountPct() : ""));
        dlcTable.setPlaceholder(new Label("Bu oyunun mağazada DLC'si yok."));
        dlcTable.setRowFactory(tv -> {
            TableRow<CatalogItem> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    load(row.getItem().productId());
                }
            });
            return row;
        });

        achNameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        achDescriptionColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().description() == null ? "" : c.getValue().description()));
        achPointsColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().points())));
        achRarityColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.percent(c.getValue().unlockPct())));
        achievementTable.setPlaceholder(new Label("Bu oyunun başarımı yok."));

        recommendBox.setItems(FXCollections.observableArrayList(RECOMMEND, NOT_RECOMMEND));
        recommendBox.setValue(RECOMMEND);
        reviewArea.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= SocialService.MAX_REVIEW_LENGTH ? change : null));
    }

    /**
     * Ürün detayını from ekranının yerine (ana menünün orta alanına) açar; geri düğmesi
     * from'u olduğu gibi geri koyar (filtreler, sayfa, seçim korunur). Mağaza ve istek
     * listesi bunu kullanır. backText: geri düğmesinin metni.
     */
    public static void open(Parent from, int productId, String backText) {
        if (!(from.getParent() instanceof BorderPane host)) {
            return;
        }
        try {
            FXMLLoader loader = new FXMLLoader(ProductController.class.getResource("/fxml/player/product.fxml"));
            Parent detail = loader.load();
            ProductController controller = loader.getController();
            controller.backButton.setText("‹ " + backText);
            controller.show(productId, () -> host.setCenter(from));
            host.setCenter(detail);
        } catch (IOException | RuntimeException e) {
            Alerts.error(e);
        }
    }

    /** Ürünü yükler. back: "Mağazaya dön" düğmesine basılınca çalışır. */
    public void show(int productId, Runnable back) {
        this.onBack = back;
        load(productId);
    }

    @FXML
    private void onBack() {
        onBack.run();
    }

    @FXML
    private void onBaseGame() {
        if (detail != null && detail.item().baseGameId() != null) {
            load(detail.item().baseGameId());
        }
    }

    @FXML
    private void onWishlist() {
        if (detail == null) {
            return;
        }
        int productId = detail.item().productId();
        boolean add = !detail.wishlisted();
        wishlistButton.setDisable(true);
        Background.run("wishlist-toggle", () -> {
            if (add) {
                social.addToWishlist(productId);
            } else {
                social.removeFromWishlist(productId);
            }
            return null;
        }, done -> reload(), () -> wishlistButton.setDisable(false));
    }

    @FXML
    private void onSaveReview() {
        if (detail == null) {
            return;
        }
        Review mine = detail.myReview();
        int gameId = detail.gameId();
        boolean recommended = RECOMMEND.equals(recommendBox.getValue());
        String body = reviewArea.getText();
        setReviewBusy(true);
        setReviewStatus("Kaydediliyor…", false);
        Background.run("review-save", () -> {
            try {
                social.saveReview(mine == null ? null : mine.reviewId(), gameId, recommended, body);
                return null;
            } catch (SQLException | IllegalArgumentException | IllegalStateException e) {
                return e instanceof SQLException ? DbErrors.message(e) : e.getMessage();
            }
        }, error -> {
            if (error != null) {
                setReviewStatus(error, true);
            } else {
                reload();
            }
        }, () -> setReviewBusy(false));
    }

    @FXML
    private void onDeleteReview() {
        if (detail == null || detail.myReview() == null) {
            return;
        }
        int reviewId = detail.myReview().reviewId();
        setReviewBusy(true);
        Background.run("review-delete", () -> {
            social.deleteReview(reviewId);
            return null;
        }, done -> reload(), () -> setReviewBusy(false));
    }

    @FXML
    private void onAddToCart() {
        if (detail == null) {
            return;
        }
        Cart.addForSelf(detail.item());
        updateCartButton();
    }

    // ------------------------------------------------------------------

    private void load(int productId) {
        load(productId, false);
    }

    /** Aynı ürünü yeniden yükler (istek listesi, değerlendirme sonrası); kaydırma yerinde kalır. */
    private void reload() {
        if (detail != null) {
            load(detail.item().productId(), true);
        }
    }

    private void load(int productId, boolean keepScroll) {
        double scroll = root.getVvalue();
        content.setDisable(true);
        loadingLabel.setText("Yükleniyor…");
        Background.run("product-detail", () -> catalog.detail(productId), found -> {
            if (found.isEmpty()) {
                loadingLabel.setText("Bu ürün artık mağazada değil.");
                return;
            }
            loadingLabel.setText("");
            content.setDisable(false);
            render(found.get());
            root.setVvalue(keepScroll ? scroll : 0);
        }, null);
    }

    private void render(ProductDetail d) {
        this.detail = d;
        CatalogItem item = d.item();

        titleLabel.setText(item.title());
        List<String> meta = new ArrayList<>();
        meta.add(item.typeLabel());
        meta.add(item.publisherName());
        meta.add("Çıkış: " + Formats.date(item.releaseDate()));
        meta.add(item.ageRating() + "+ yaş");
        metaLabel.setText(String.join("  ·  ", meta));
        genresLabel.setText(item.genres() == null ? "" : item.genres());
        descriptionLabel.setText(item.description() == null ? "" : item.description());

        renderPrice(item);

        // DLC bilgisi: ana oyuna bağlantı ve sahiplik uyarısı
        boolean dlc = item.isDlc();
        show(dlcInfoBox, dlc);
        if (dlc) {
            String base = d.baseGame() != null ? d.baseGame().title() : "ana oyun";
            dlcInfoLabel.setText("Bu bir DLC: " + base + " için ek içerik."
                    + (d.baseGameOwned() ? "" : " Satın almak için önce ana oyuna sahip olmalısınız."));
            baseGameLink.setVisible(d.baseGame() != null);
            baseGameLink.setManaged(d.baseGame() != null);
        }

        // DLC listesi yalnızca oyunlarda
        show(dlcSection, !dlc);
        dlcTable.setItems(FXCollections.observableArrayList(d.dlcs()));

        // Başarımlar ve değerlendirmeler (DLC'de ana oyununkiler)
        String owner = dlc ? " (ana oyun)" : "";
        achievementsTitle.setText("Başarımlar" + owner + " · " + d.achievements().size());
        achievementTable.setItems(FXCollections.observableArrayList(d.achievements()));
        // DLC'de yorumlar ana oyunundur; özet (sayı, oran) de ana oyundan alınır
        renderReviews(dlc && d.baseGame() != null ? d.baseGame() : item, d.reviews(), owner);

        // Sahiplik, sepet ve istek listesi
        show(ownedLabel, d.owned());
        updateCartButton();
        show(wishlistButton, !d.owned());
        wishlistButton.setText(d.wishlisted() ? "İstek listesinden çıkar" : "İstek listesine ekle");

        renderMyReview(d, owner);
    }

    /**
     * Değerlendirme kutusu: oyuna sahip değilse gizli; 1 saatten az oynadıysa açıklama
     * gösterilir ve form kapalıdır (yine de kural trigger'dadır).
     */
    private void renderMyReview(ProductDetail d, String owner) {
        setReviewStatus("", false);
        boolean ownsGame = d.myPlayMinutes() != null;
        show(myReviewBox, ownsGame);
        if (!ownsGame) {
            return;
        }
        Review mine = d.myReview();
        myReviewTitle.setText("Senin değerlendirmen" + owner);
        boolean canWrite = mine != null || d.myPlayMinutes() >= REVIEW_MIN_MINUTES;
        if (mine != null) {
            myReviewInfo.setText(Formats.date(mine.createdAt() == null ? null : mine.createdAt().toLocalDate())
                    + " tarihinde yazdın. Değiştirip kaydedebilir ya da silebilirsin.");
            recommendBox.setValue(mine.recommended() ? RECOMMEND : NOT_RECOMMEND);
            reviewArea.setText(mine.body() == null ? "" : mine.body());
        } else if (canWrite) {
            myReviewInfo.setText("Bu oyunu " + Formats.minutes(d.myPlayMinutes()) + " oynadın; değerlendirme yazabilirsin.");
            recommendBox.setValue(RECOMMEND);
            reviewArea.clear();
        } else {
            myReviewInfo.setText("Değerlendirme yazmak için oyunu en az 1 saat oynamış olmalısın (şu an "
                    + Formats.minutes(d.myPlayMinutes()) + "). Kütüphaneden oynayabilirsin.");
            reviewArea.clear();
        }
        recommendBox.setDisable(!canWrite);
        reviewArea.setDisable(!canWrite);
        saveReviewButton.setDisable(!canWrite);
        show(deleteReviewButton, mine != null);
    }

    private void setReviewBusy(boolean busy) {
        saveReviewButton.setDisable(busy);
        deleteReviewButton.setDisable(busy);
    }

    private void setReviewStatus(String text, boolean error) {
        reviewStatus.setText(text);
        reviewStatus.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            reviewStatus.getStyleClass().add(error ? "error" : "success");
        }
    }

    private void renderPrice(CatalogItem item) {
        priceFlow.getChildren().clear();
        if (item.isDiscounted()) {
            Text old = new Text(Formats.money(item.basePrice()) + "  ");
            old.setStrikethrough(true);
            old.getStyleClass().add("old-price");
            Text now = new Text(Formats.money(item.currentPrice()));
            now.getStyleClass().add("price");
            priceFlow.getChildren().addAll(old, now);
            discountLabel.setText("-%" + item.discountPct()
                    + (item.discountEndsAt() == null ? "" : " · " + Formats.dateTime(item.discountEndsAt()) + "'e kadar"));
        } else {
            Text now = new Text(item.currentPrice().signum() == 0 ? "Ücretsiz" : Formats.money(item.currentPrice()));
            now.getStyleClass().add("price");
            priceFlow.getChildren().add(now);
        }
        show(discountLabel, item.isDiscounted());
    }

    private void renderReviews(CatalogItem item, List<ProductReview> reviews, String owner) {
        if (reviews.isEmpty()) {
            reviewSummaryLabel.setText("Değerlendirmeler" + owner + " · henüz değerlendirme yok");
        } else if (item.reviewCount() == 0) {
            // DLC'nin ana oyunu mağazadan kaldırılmış: oran bilinmiyor, yalnızca yorumlar gösterilir
            reviewSummaryLabel.setText("Değerlendirmeler" + owner + " · son " + reviews.size() + " tanesi");
        } else {
            reviewSummaryLabel.setText("Değerlendirmeler" + owner + " · "
                    + StoreController.ratingText(item) + (item.reviewCount() > reviews.size()
                    ? " · son " + reviews.size() + " tanesi gösteriliyor" : ""));
        }
        reviewsBox.getChildren().clear();
        for (ProductReview r : reviews) {
            Label header = new Label((r.username() == null ? "Pasif hesap" : r.username())
                    + "  ·  " + (r.recommended() ? "Tavsiye ediyor" : "Tavsiye etmiyor")
                    + "  ·  " + Formats.date(r.createdAt() == null ? null : r.createdAt().toLocalDate()));
            header.getStyleClass().add(r.recommended() ? "review-positive" : "review-negative");
            VBox card = new VBox(4, header);
            if (r.body() != null && !r.body().isBlank()) {
                Label body = new Label(r.body());
                body.setWrapText(true);
                card.getChildren().add(body);
            }
            card.getStyleClass().add("review-card");
            reviewsBox.getChildren().add(card);
        }
    }

    private void updateCartButton() {
        if (detail == null) {
            return;
        }
        boolean owned = detail.owned();
        boolean inCart = Cart.containsForSelf(detail.item().productId());
        show(cartButton, !owned);
        cartButton.setDisable(inCart);
        cartButton.setText(inCart ? "Sepette" : "Sepete ekle");
        cartNote.setText(inCart ? "Satın almak için soldaki menüden Sepet'e gidin." : "");
    }

    private static void show(javafx.scene.Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }
}
