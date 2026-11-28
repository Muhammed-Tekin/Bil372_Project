package tr.edu.etu.bil372.store.ui.player;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import tr.edu.etu.bil372.store.db.DbErrors;
import tr.edu.etu.bil372.store.model.WalletTx;
import tr.edu.etu.bil372.store.service.WalletService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Cüzdan (FR-05): bakiye, bakiye yükleme ve hareketler. Yükleme tek bir deposit() çağrısıdır;
 * bakiye ve DEPOSIT hareketi veritabanında birlikte yazılır. Oyuncu bakiyesini doğrudan
 * değiştiremez (NFR-05); tutar kuralı (0 < tutar ≤ 5.000) hem burada hem fonksiyonda denetlenir.
 */
public class WalletController {

    private record Snapshot(BigDecimal balance, List<WalletTx> history) {
    }

    /** Yüklemenin sonucu: başarılıysa yeni bakiye, değilse veritabanı hatası. */
    private record Deposit(BigDecimal newBalance, SQLException error) {
    }

    private static final String[] QUICK_AMOUNTS = {"50", "100", "250", "500"};

    private final WalletService wallet = new WalletService();

    @FXML
    private Label balanceLabel;
    @FXML
    private TextField amountField;
    @FXML
    private HBox quickBox;
    @FXML
    private Button depositButton;
    @FXML
    private Label statusLabel;
    @FXML
    private Label historyTitle;
    @FXML
    private TableView<WalletTx> table;
    @FXML
    private TableColumn<WalletTx, String> dateColumn;
    @FXML
    private TableColumn<WalletTx, String> typeColumn;
    @FXML
    private TableColumn<WalletTx, WalletTx> amountColumn;
    @FXML
    private TableColumn<WalletTx, String> orderColumn;

    @FXML
    private void initialize() {
        dateColumn.setCellValueFactory(c -> new SimpleStringProperty(Formats.dateTime(c.getValue().createdAt())));
        typeColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().typeLabel()));
        orderColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().orderId() == null ? "" : "#" + c.getValue().orderId()));
        amountColumn.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        amountColumn.setCellFactory(col -> new AmountCell());

        for (String amount : QUICK_AMOUNTS) {
            Button b = new Button(amount + " TL");
            b.setOnAction(e -> {
                amountField.setText(amount);
                amountField.requestFocus();
            });
            quickBox.getChildren().add(b);
        }
        amountField.setOnAction(e -> onDeposit());
        setStatus("", false);
        reload();
    }

    @FXML
    private void onDeposit() {
        BigDecimal amount;
        try {
            amount = WalletService.parseAmount(amountField.getText());
        } catch (IllegalArgumentException e) {
            setStatus(e.getMessage(), true);
            return;
        }
        setBusy(true);
        setStatus("Yükleniyor…", false);
        Background.run("wallet-deposit", () -> {
            try {
                return new Deposit(wallet.deposit(amount), null);
            } catch (SQLException e) {
                return new Deposit(null, e);
            }
        }, result -> {
            if (result.error() != null) {
                // Veritabanı hatası (ör. GS012) durum satırında gösterilir; "Yükleniyor…" kalmaz
                setStatus(DbErrors.message(result.error()) + " Bakiye değişmedi.", true);
                return;
            }
            amountField.clear();
            setStatus(Formats.money(amount) + " yüklendi. Yeni bakiye: " + Formats.money(result.newBalance()) + ".", false);
            reload();
        }, () -> setBusy(false));
    }

    private void reload() {
        Background.run("wallet-load", () -> new Snapshot(wallet.balance(), wallet.history()), s -> {
            balanceLabel.setText(Formats.money(s.balance()));
            table.setItems(FXCollections.observableArrayList(s.history()));
            historyTitle.setText("Hareketler · " + s.history().size());
        }, null);
    }

    private void setBusy(boolean busy) {
        depositButton.setDisable(busy);
        amountField.setDisable(busy);
        quickBox.setDisable(busy);
    }

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().removeAll("error", "success");
        if (!text.isEmpty()) {
            statusLabel.getStyleClass().add(error ? "error" : "success");
        }
    }

    /** Tutar: gelen para yeşil "+", harcama kırmızı "−". */
    private static final class AmountCell extends TableCell<WalletTx, WalletTx> {
        @Override
        protected void updateItem(WalletTx tx, boolean empty) {
            super.updateItem(tx, empty);
            getStyleClass().removeAll("amount-in", "amount-out");
            if (empty || tx == null) {
                setText(null);
                return;
            }
            setText((tx.isIncoming() ? "+" : "−") + Formats.money(tx.amount().abs()));
            getStyleClass().add(tx.isIncoming() ? "amount-in" : "amount-out");
        }
    }
}
