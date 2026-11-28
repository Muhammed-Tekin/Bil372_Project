package tr.edu.etu.bil372.store.ui.admin;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.PendingRefund;
import tr.edu.etu.bil372.store.service.RefundService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * İade talepleri (FR-18, demo adım 8). Bekleyen talepler onay anındaki uygunlukla listelenir;
 * admin seçtiği talebi onaylar ya da reddeder. Onay process_refund'dır ve tek transaction'da
 * çalışır (RefundService.decide): talep APPROVED olur, tutar ödeyenin cüzdanına döner, ürün
 * alıcının kütüphanesinden çıkar. Uygun olmayan talep onaylanamaz, yalnızca reddedilir.
 * Liste bir kez yüklenir; arama ve "yalnızca onaylanabilenler" bellekte uygulanır.
 */
public class RefundsController {

    /** Kararın sonucu: başarılıysa hata boştur. */
    private record Decision(PendingRefund refund, boolean approve, SQLException error) {
    }

    private final RefundService refunds = new RefundService();
    private final ObservableList<PendingRefund> items = FXCollections.observableArrayList();
    private final FilteredList<PendingRefund> filtered = new FilteredList<>(items);

    @FXML
    private Label summaryLabel;
    @FXML
    private TextField searchField;
    @FXML
    private CheckBox approvableBox;
    @FXML
    private TableView<PendingRefund> table;
    @FXML
    private TableColumn<PendingRefund, String> idColumn;
    @FXML
    private TableColumn<PendingRefund, String> requestedColumn;
    @FXML
    private TableColumn<PendingRefund, String> titleColumn;
    @FXML
    private TableColumn<PendingRefund, String> buyerColumn;
    @FXML
    private TableColumn<PendingRefund, String> recipientColumn;
    @FXML
    private TableColumn<PendingRefund, String> amountColumn;
    @FXML
    private TableColumn<PendingRefund, String> playColumn;
    @FXML
    private TableColumn<PendingRefund, String> dayColumn;
    @FXML
    private TableColumn<PendingRefund, String> eligibleColumn;
    @FXML
    private Label detailLabel;
    @FXML
    private Label reasonLabel;
    @FXML
    private Label statusLabel;
    @FXML
    private Button approveButton;
    @FXML
    private Button rejectButton;
    @FXML
    private Button refreshButton;

    @FXML
    private void initialize() {
        idColumn.setCellValueFactory(c -> new SimpleStringProperty("#" + c.getValue().refundId()));
        requestedColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.dateTime(c.getValue().requestedAt())));
        titleColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().title() + " (" + c.getValue().typeLabel() + ")"));
        buyerColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().buyerName()));
        recipientColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().isGift() ? c.getValue().recipientName() + " (hediye)" : "Kendisi"));
        amountColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.money(c.getValue().amount())));
        playColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.minutes(c.getValue().playMinutes())));
        dayColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().requestDay() + ". gün"));
        eligibleColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().canApprove() ? "Onaylanabilir" : c.getValue().blockReason()));
        table.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(PendingRefund r, boolean empty) {
                super.updateItem(r, empty);
                getStyleClass().remove("row-blocked");
                if (!empty && r != null && !r.canApprove()) {
                    getStyleClass().add("row-blocked");
                }
            }
        });
        table.setItems(filtered);
        table.getSelectionModel().selectedItemProperty().addListener((obs, o, r) -> showDetail(r));

        searchField.textProperty().addListener((obs, o, n) -> applyFilter());
        approvableBox.selectedProperty().addListener((obs, o, n) -> applyFilter());

        setStatus("", false);
        showDetail(null);
        reload();
    }

    @FXML
    private void onRefresh() {
        setStatus("", false);
        reload();
    }

    @FXML
    private void onApprove() {
        decide(true);
    }

    @FXML
    private void onReject() {
        decide(false);
    }

    // ------------------------------------------------------------------

    private void decide(boolean approve) {
        PendingRefund r = table.getSelectionModel().getSelectedItem();
        if (r == null || !confirm(r, approve)) {
            return;
        }
        setBusy(true);
        setStatus(approve ? "Onaylanıyor…" : "Reddediliyor…", false);
        Background.run("refund-decide", () -> {
            try {
                refunds.decide(r.refundId(), approve);
                return new Decision(r, approve, null);
            } catch (SQLException e) {
                return new Decision(r, approve, e);
            }
        }, d -> {
            if (d.error() != null) {
                setStatus("Talep #" + r.refundId() + ": " + DbErrors.message(d.error())
                        + " Hiçbir değişiklik yapılmadı.", true);
            } else if (approve) {
                setStatus("Talep #" + r.refundId() + " onaylandı: " + Formats.money(r.amount()) + " "
                        + r.buyerName() + " kullanıcısının cüzdanına döndü, \"" + r.title() + "\" "
                        + (r.isGift() ? r.recipientName() + " kullanıcısının" : "onun")
                        + " kütüphanesinden çıktı.", false);
            } else {
                setStatus("Talep #" + r.refundId() + " reddedildi.", false);
            }
            reload();
        }, () -> setBusy(false));
    }

    private boolean confirm(PendingRefund r, boolean approve) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(approve ? "İadeyi onayla" : "İadeyi reddet");
        alert.setHeaderText("Talep #" + r.refundId() + " · \"" + r.title() + "\" · " + Formats.money(r.amount()));
        alert.setContentText(approve
                ? Formats.money(r.amount()) + " " + r.buyerName() + " kullanıcısının cüzdanına dönecek ve ürün "
                  + (r.isGift() ? r.recipientName() + " kullanıcısının" : "onun") + " kütüphanesinden çıkacak"
                  + ("GAME".equals(r.productType()) ? " (oyuna bağlı DLC'ler de)." : ".")
                : "Talep reddedilecek; bakiye ve kütüphane değişmez. Bu karar geri alınamaz.");
        ButtonType yes = new ButtonType(approve ? "Onayla" : "Reddet", ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType("Vazgeç", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(yes, no);
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == yes;
    }

    private void reload() {
        setBusy(true);
        Integer selectedId = Optional.ofNullable(table.getSelectionModel().getSelectedItem())
                .map(PendingRefund::refundId).orElse(null);
        Background.run("refunds-load", refunds::pending, list -> render(list, selectedId), () -> setBusy(false));
    }

    private void render(List<PendingRefund> list, Integer selectedId) {
        items.setAll(list);
        long approvable = list.stream().filter(PendingRefund::canApprove).count();
        summaryLabel.setText(list.size() + " bekleyen talep · " + approvable + " onaylanabilir");
        applyFilter();
        filtered.stream()
                .filter(r -> selectedId != null && r.refundId() == selectedId)
                .findFirst()
                .ifPresentOrElse(r -> table.getSelectionModel().select(r), () -> showDetail(null));
    }

    private void applyFilter() {
        String text = normalize(searchField.getText());
        boolean onlyApprovable = approvableBox.isSelected();
        filtered.setPredicate(r -> (!onlyApprovable || r.canApprove())
                && (text.isEmpty()
                    || normalize(r.title()).contains(text)
                    || normalize(r.buyerName()).contains(text)
                    || normalize(r.recipientName()).contains(text)
                    || ("#" + r.refundId()).equals(text)));
    }

    private void showDetail(PendingRefund r) {
        if (r == null) {
            detailLabel.setText("Bir talep seçin.");
            reasonLabel.setText("");
        } else {
            detailLabel.setText("Talep #" + r.refundId() + " · sipariş #" + r.orderId()
                    + " (" + Formats.dateTime(r.orderDate()) + ") · " + r.title() + " · "
                    + Formats.money(r.amount()) + " · alıcının oynama süresi " + Formats.minutes(r.playMinutes())
                    + (r.canApprove() ? "" : " · Onaylanamaz: " + r.blockReason().toLowerCase(Locale.forLanguageTag("tr"))));
            reasonLabel.setText("Gerekçe: " + (r.reason() == null ? "(yazılmamış)" : r.reason()));
        }
        updateButtons();
    }

    private void updateButtons() {
        PendingRefund r = table.getSelectionModel().getSelectedItem();
        boolean busy = refreshButton.isDisabled();
        approveButton.setDisable(busy || r == null || !r.canApprove());
        rejectButton.setDisable(busy || r == null);
    }

    private void setBusy(boolean busy) {
        refreshButton.setDisable(busy);
        table.setDisable(busy);
        updateButtons();
    }

    /** Türkçe büyük/küçük harf farkını kaldırır (mağaza aramasıyla aynı kural: ı/İ → i). */
    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.strip().toLowerCase(Locale.forLanguageTag("tr")).replace('ı', 'i');
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }
}
