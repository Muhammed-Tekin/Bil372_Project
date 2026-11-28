package tr.edu.etu.bil372.store.ui.publisher;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import tr.edu.etu.bil372.store.model.SalesRow;
import tr.edu.etu.bil372.store.service.PublisherService;
import tr.edu.etu.bil372.store.ui.common.Background;
import tr.edu.etu.bil372.store.ui.common.Cells;
import tr.edu.etu.bil372.store.ui.common.Formats;

/**
 * Satış raporları (FR-16): seçilen dönemde aylık satış ve gelir, ürün bazında en çok
 * satanlar, indirim etkisi (indirimle satılan adet ve gelir payı) ve iade oranı. Veri
 * v_publisher_sales'ten gelir; view yayıncıya yalnızca kendi ürünlerini gösterir ve sorgu
 * kullanıcı koşulunu ayrıca yazar (en büyük yayıncıda ~50 ms).
 */
public class SalesController {

    /** Dönem adı → son kaç ay (null: bütün zamanlar). */
    private static final Map<String, Integer> PERIODS = new LinkedHashMap<>();

    static {
        PERIODS.put("Son 3 ay", 3);
        PERIODS.put("Son 6 ay", 6);
        PERIODS.put("Son 12 ay", 12);
        PERIODS.put("Bütün zamanlar", null);
    }

    private record Snapshot(List<SalesRow> months, List<SalesRow> products) {
    }

    private final PublisherService publisher = new PublisherService();

    @FXML
    private ComboBox<String> periodBox;
    @FXML
    private FlowPane statsPane;
    @FXML
    private TableView<SalesRow> productTable;
    @FXML
    private TableColumn<SalesRow, String> pTitleColumn;
    @FXML
    private TableColumn<SalesRow, Long> pUnitsColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> pNetColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> pRefundRateColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> pDiscountShareColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> pDiscountRevenueColumn;
    @FXML
    private TableView<SalesRow> monthTable;
    @FXML
    private TableColumn<SalesRow, String> mMonthColumn;
    @FXML
    private TableColumn<SalesRow, Long> mUnitsColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> mGrossColumn;
    @FXML
    private TableColumn<SalesRow, Long> mRefundsColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> mRefundedColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> mNetColumn;
    @FXML
    private TableColumn<SalesRow, BigDecimal> mDiscountShareColumn;

    @FXML
    private void initialize() {
        Cells.text(pTitleColumn, SalesRow::title);
        Cells.count(pUnitsColumn, SalesRow::unitsSold);
        Cells.money(pNetColumn, SalesRow::netRevenue);
        Cells.percent(pRefundRateColumn, SalesRow::refundRatePct);
        Cells.percent(pDiscountShareColumn, SalesRow::discountedSharePct);
        Cells.money(pDiscountRevenueColumn, SalesRow::discountedRevenue);

        Cells.text(mMonthColumn, r -> Formats.month(r.month()));
        Cells.count(mUnitsColumn, SalesRow::unitsSold);
        Cells.money(mGrossColumn, SalesRow::grossRevenue);
        Cells.count(mRefundsColumn, SalesRow::refundCount);
        Cells.money(mRefundedColumn, SalesRow::refundedAmount);
        Cells.money(mNetColumn, SalesRow::netRevenue);
        Cells.percent(mDiscountShareColumn, SalesRow::discountedSharePct);

        periodBox.setItems(FXCollections.observableArrayList(PERIODS.keySet()));
        periodBox.setValue("Son 12 ay");
        periodBox.valueProperty().addListener((obs, o, n) -> reload());
        reload();
    }

    private void reload() {
        Integer months = PERIODS.get(periodBox.getValue());
        periodBox.setDisable(true);
        Background.run("publisher-sales", () -> new Snapshot(publisher.monthly(months), publisher.byProduct(months)),
                this::render, () -> periodBox.setDisable(false));
    }

    private void render(Snapshot s) {
        monthTable.setItems(FXCollections.observableArrayList(s.months()));
        productTable.setItems(FXCollections.observableArrayList(s.products()));

        long units = s.months().stream().mapToLong(SalesRow::unitsSold).sum();
        long refunds = s.months().stream().mapToLong(SalesRow::refundCount).sum();
        long discounted = s.months().stream().mapToLong(SalesRow::discountedUnits).sum();
        BigDecimal gross = sum(s.months(), SalesRow::grossRevenue);
        BigDecimal refunded = sum(s.months(), SalesRow::refundedAmount);
        BigDecimal net = sum(s.months(), SalesRow::netRevenue);
        statsPane.getChildren().setAll(
                Cells.stat("Satılan adet", Formats.count(units)),
                Cells.stat("Brüt gelir", Formats.money(gross)),
                Cells.stat("İade", Formats.count(refunds) + " · " + Formats.money(refunded)),
                Cells.stat("Net gelir", Formats.money(net)),
                Cells.stat("İade oranı", Formats.percent(pct(refunds, units))),
                Cells.stat("İndirimli satış payı", Formats.percent(pct(discounted, units))),
                Cells.stat("Satılan ürün", Formats.count((long) s.products().size())));
    }

    private static BigDecimal sum(List<SalesRow> rows, java.util.function.Function<SalesRow, BigDecimal> f) {
        return rows.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal pct(long part, long whole) {
        return whole == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(part * 100L).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }
}
