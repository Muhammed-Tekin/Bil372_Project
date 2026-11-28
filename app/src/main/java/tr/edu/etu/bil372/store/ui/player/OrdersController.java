package tr.edu.etu.bil372.store.ui.player;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.VBox;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.OrderSummary;
import tr.edu.etu.bil372.store.model.RefundRow;
import tr.edu.etu.bil372.store.service.RefundService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Siparişlerim ve iade talebi (FR-08). Üstte oyuncunun ödediği siparişler, altta seçilen
 * siparişin kalemleri ve iade durumları (v_refund_eligibility). "İade iste" yalnızca
 * koşulları sağlayan ve daha önce talep edilmemiş kalemlerde görünür; kurallar yine de
 * request_refund() içinde denetlenir (GS007, GS010, GS013). Talebi admin onaylar (FR-18).
 */
public class OrdersController {

    private final RefundService refunds = new RefundService();

    @FXML
    private Label summaryLabel;
    @FXML
    private TableView<OrderSummary> ordersTable;
    @FXML
    private TableColumn<OrderSummary, String> orderNoColumn;
    @FXML
    private TableColumn<OrderSummary, String> orderDateColumn;
    @FXML
    private TableColumn<OrderSummary, String> itemCountColumn;
    @FXML
    private TableColumn<OrderSummary, String> totalColumn;
    @FXML
    private TableColumn<OrderSummary, String> statusColumn;
    @FXML
    private Label itemsTitle;
    @FXML
    private Label statusLabel;
    @FXML
    private TableView<RefundRow> itemsTable;
    @FXML
    private TableColumn<RefundRow, String> titleColumn;
    @FXML
    private TableColumn<RefundRow, String> typeColumn;
    @FXML
    private TableColumn<RefundRow, String> recipientColumn;
    @FXML
    private TableColumn<RefundRow, String> paidColumn;
    @FXML
    private TableColumn<RefundRow, String> playColumn;
    @FXML
    private TableColumn<RefundRow, String> refundColumn;
    @FXML
    private TableColumn<RefundRow, RefundRow> actionColumn;

    @FXML
    private void initialize() {
        orderNoColumn.setCellValueFactory(c -> new SimpleStringProperty("#" + c.getValue().orderId()));
        orderDateColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.dateTime(c.getValue().orderDate())));
        itemCountColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().itemsLabel()));
        totalColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.money(c.getValue().total())));
        statusColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().statusLabel()));

        titleColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().title()));
        typeColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().typeLabel()));
        recipientColumn.setCellValueFactory(c -> new SimpleStringProperty(recipientText(c.getValue())));
        paidColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.money(c.getValue().paidAmount())));
        playColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.minutes(c.getValue().playMinutes())));
        refundColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().refundLabel()));
        actionColumn.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        actionColumn.setCellFactory(col -> new RefundCell());

        // Yükleme sırasında seçim değişince durum mesajı korunur; yalnızca kullanıcı
        // başka bir siparişe tıklayınca silinir
        ordersTable.getSelectionModel().selectedItemProperty().addListener((obs, o, order) -> loadItems(order));
        ordersTable.setOnMouseClicked(e -> setStatus("", false));
        setStatus("", false);
        loadOrders(null);
    }

    @FXML
    private void onRefresh() {
        OrderSummary selected = ordersTable.getSelectionModel().getSelectedItem();
        setStatus("", false);
        loadOrders(selected == null ? null : selected.orderId());
    }

    // ------------------------------------------------------------------

    /** Siparişleri yükler; selectOrderId verilmişse onu, verilmemişse en yenisini seçer. */
    private void loadOrders(Integer selectOrderId) {
        Background.run("orders-load", refunds::myOrders, orders -> {
            ordersTable.setItems(FXCollections.observableArrayList(orders));
            summaryLabel.setText(orders.size() + " sipariş");
            OrderSummary toSelect = orders.stream()
                    .filter(o -> selectOrderId != null && o.orderId() == selectOrderId)
                    .findFirst()
                    .orElse(orders.isEmpty() ? null : orders.get(0));
            if (toSelect != null) {
                ordersTable.getSelectionModel().select(toSelect);
                ordersTable.scrollTo(toSelect);
            } else {
                loadItems(null);
            }
        }, null);
    }

    private void loadItems(OrderSummary order) {
        if (order == null) {
            itemsTitle.setText("Sipariş kalemleri");
            itemsTable.getItems().clear();
            return;
        }
        itemsTitle.setText("Sipariş #" + order.orderId() + " · " + Formats.dateTime(order.orderDate()));
        Background.run("order-items", () -> refunds.orderItems(order.orderId()),
                (List<RefundRow> rows) -> itemsTable.setItems(FXCollections.observableArrayList(rows)), null);
    }

    private void requestRefund(RefundRow row) {
        Optional<String> reason = askReason(row);
        if (reason.isEmpty()) {
            return;
        }
        itemsTable.setDisable(true);
        Background.run("refund-request", () -> {
            try {
                return Optional.of(refunds.request(row.itemId(), reason.get()));
            } catch (SQLException e) {
                String message = DbErrors.message(e);
                Platform.runLater(() -> setStatus("\"" + row.title() + "\": " + message, true));
                return Optional.<Integer>empty();
            }
        }, refundId -> refundId.ifPresent(id -> setStatus("\"" + row.title() + "\" için iade talebi gönderildi (talep #"
                        + id + "). Admin onaylayınca " + Formats.money(row.paidAmount())
                        + " cüzdanınıza döner ve ürün kütüphaneden çıkar.", false)),
                () -> {
                    itemsTable.setDisable(false);
                    loadOrders(row.orderId());
                });
    }

    /** İade onayı ve isteğe bağlı gerekçe. İptalde boş döner. */
    private Optional<String> askReason(RefundRow row) {
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("İade talebi");
        dialog.setHeaderText("\"" + row.title() + "\" için " + Formats.money(row.paidAmount()) + " iade istensin mi?");

        TextArea reasonArea = new TextArea();
        reasonArea.setPromptText("Gerekçe (isteğe bağlı, en fazla " + RefundService.MAX_REASON_LENGTH + " karakter)");
        reasonArea.setWrapText(true);
        reasonArea.setPrefRowCount(3);
        reasonArea.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= RefundService.MAX_REASON_LENGTH ? change : null));
        String note = row.recipientId() == Session.current().userId()
                ? "Talebi admin onaylayınca tutar cüzdanınıza döner ve ürün kütüphanenizden çıkar."
                : "Bu bir hediye: onaylanınca tutar size döner, ürün " + row.recipientName() + " kullanıcısının kütüphanesinden çıkar.";
        Label noteLabel = new Label(note);
        noteLabel.setWrapText(true);
        noteLabel.getStyleClass().add("muted");
        VBox content = new VBox(8, noteLabel, reasonArea);
        content.setPrefWidth(420);
        dialog.getDialogPane().setContent(content);

        ButtonType send = new ButtonType("İade iste", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Vazgeç", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(send, cancel);
        dialog.setResultConverter(b -> b == send ? reasonArea.getText() : null);
        return dialog.showAndWait();
    }

    private String recipientText(RefundRow row) {
        if (row.recipientId() == Session.current().userId()) {
            return "Kendim";
        }
        return (row.recipientName() == null ? "#" + row.recipientId() : row.recipientName()) + " (hediye)";
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }

    // ------------------------------------------------------------------

    /** "İade iste" düğmesi; yalnızca talep açılabilen kalemlerde. */
    private final class RefundCell extends TableCell<RefundRow, RefundRow> {
        private final Button button = new Button("İade iste");

        RefundCell() {
            button.setOnAction(e -> {
                RefundRow row = getItem();
                if (row != null) {
                    requestRefund(row);
                }
            });
        }

        @Override
        protected void updateItem(RefundRow row, boolean empty) {
            super.updateItem(row, empty);
            setGraphic(empty || row == null || !row.canRequest() ? null : button);
        }
    }
}
