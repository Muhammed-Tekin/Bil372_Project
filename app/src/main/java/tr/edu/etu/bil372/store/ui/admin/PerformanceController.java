package tr.edu.etu.bil372.store.ui.admin;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import tr.edu.etu.bil372.store.model.BenchmarkJob;
import tr.edu.etu.bil372.store.model.PlanComparison;
import tr.edu.etu.bil372.store.model.PlanComparison.Plan;
import tr.edu.etu.bil372.store.service.ReportService;
import tr.edu.etu.bil372.store.ui.common.Background;

/**
 * Performans ekranı (FR-20, S-10, TK-16). Seçilen iş indeksler açıkken ve planlayıcıda indeks
 * taramaları kapalıyken EXPLAIN (ANALYZE, BUFFERS) ile ölçülür; iki plan ve iki süre yan
 * yana gösterilir. İndeksler DROP INDEX ile değil SET LOCAL ile kapatılır (yalnızca o
 * transaction için; sonunda ROLLBACK). İndeks bazında karşılaştırma raporda
 * 07_index_benchmark.sql çıktısıyla yapılır.
 */
public class PerformanceController {

    private static final Locale TR = Locale.forLanguageTag("tr");

    private final ReportService reports = new ReportService();

    @FXML
    private ComboBox<BenchmarkJob> jobBox;
    @FXML
    private Button compareButton;
    @FXML
    private Label indexLabel;
    @FXML
    private Label statusLabel;
    @FXML
    private Label summaryLabel;
    @FXML
    private Label indexedTimeLabel;
    @FXML
    private Label indexedNodeLabel;
    @FXML
    private TextArea indexedPlanArea;
    @FXML
    private Label noIndexTimeLabel;
    @FXML
    private Label noIndexNodeLabel;
    @FXML
    private TextArea noIndexPlanArea;

    @FXML
    private void initialize() {
        jobBox.valueProperty().addListener((obs, o, job) -> {
            indexLabel.setText(job == null || job.index().isEmpty() ? "" : "İlgili indeks: " + job.index());
            clearResult();
        });
        clearResult();
        setBusy(true);
        statusLabel.setText("Örnek değerler seçiliyor…");
        Background.run("benchmark-jobs", reports::benchmarkJobs, this::showJobs, () -> setBusy(false));
    }

    @FXML
    private void onCompare() {
        BenchmarkJob job = jobBox.getValue();
        if (job == null) {
            return;
        }
        clearResult();
        setBusy(true);
        statusLabel.setText("Ölçülüyor: her iki durumda bir ısınma, bir ölçüm. Analitik sorgularda 30 sn'yi bulabilir…");
        Background.run("benchmark-compare", () -> reports.compare(job), result -> show(job, result),
                () -> setBusy(false));
    }

    // ------------------------------------------------------------------

    private void showJobs(List<BenchmarkJob> jobs) {
        jobBox.setItems(FXCollections.observableArrayList(jobs));
        jobBox.getSelectionModel().selectFirst();
        statusLabel.setText("");
    }

    private void show(BenchmarkJob job, PlanComparison result) {
        if (jobBox.getValue() != job) {
            return;
        }
        showPlan(result.indexed(), indexedTimeLabel, indexedNodeLabel, indexedPlanArea);
        showPlan(result.withoutIndexes(), noIndexTimeLabel, noIndexNodeLabel, noIndexPlanArea);
        double x = result.speedup();
        String verdict;
        if (x >= 2) {
            verdict = "İndeksle " + number(x, x >= 10 ? 0 : 1) + " kat hızlı.";
        } else if (x > 0 && x <= 0.5) {
            verdict = "İndekssiz plan " + number(1 / x, 1) + " kat hızlı.";
        } else {
            verdict = "Belirgin fark yok (" + number(x, 2) + " kat): sorgu tablonun büyük kısmını okuyor; "
                    + "planlayıcı indeks açıkken de sıralı okumayı seçebilir.";
        }
        summaryLabel.setText(verdict);
        statusLabel.setText("Süreler EXPLAIN ANALYZE'ın \"Execution Time\" değeridir (ısınma turundan sonra).");
    }

    private static void showPlan(Plan plan, Label time, Label node, TextArea area) {
        time.setText(number(plan.executionMs(), plan.executionMs() < 10 ? 3 : 1) + " ms");
        node.setText(plan.scanNodes());
        area.setText(plan.text());
    }

    private void clearResult() {
        for (Label l : List.of(indexedTimeLabel, noIndexTimeLabel)) {
            l.setText("—");
        }
        indexedNodeLabel.setText("");
        noIndexNodeLabel.setText("");
        indexedPlanArea.clear();
        noIndexPlanArea.clear();
        summaryLabel.setText("");
    }

    private void setBusy(boolean busy) {
        compareButton.setDisable(busy);
        jobBox.setDisable(busy);
    }

    private static String number(double value, int digits) {
        NumberFormat f = NumberFormat.getNumberInstance(TR);
        f.setMinimumFractionDigits(digits);
        f.setMaximumFractionDigits(digits);
        return f.format(value);
    }
}
