package tr.edu.etu.bil372.store.ui.admin;

import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import tr.edu.etu.bil372.store.model.AnalyticQuery;
import tr.edu.etu.bil372.store.model.QueryResult;
import tr.edu.etu.bil372.store.service.ReportService;
import tr.edu.etu.bil372.store.ui.common.Background;

/**
 * Analitik raporlar (FR-19). 7 sorgudan biri seçilir ve çalıştırılır; sonuç sütunları
 * sorgudan geldiği için tablo her çalıştırmada yeniden kurulur. Sorgunun SQL'i ekranda
 * açılıp gösterilebilir (demo ve rapor için). Sorgular tam veride 0,3–6 sn sürer; bu sırada
 * düğmeler kapalıdır.
 */
public class ReportsController {

    private final ReportService reports = new ReportService();

    @FXML
    private ComboBox<AnalyticQuery> queryBox;
    @FXML
    private Button runButton;
    @FXML
    private Label questionLabel;
    @FXML
    private TitledPane sqlPane;
    @FXML
    private TextArea sqlArea;
    @FXML
    private TableView<List<String>> table;
    @FXML
    private Label resultLabel;

    @FXML
    private void initialize() {
        queryBox.setItems(FXCollections.observableArrayList(ReportService.queries()));
        queryBox.valueProperty().addListener((obs, o, q) -> showQuery(q));
        queryBox.getSelectionModel().selectFirst();
        sqlPane.setExpanded(false);
    }

    @FXML
    private void onRun() {
        AnalyticQuery q = queryBox.getValue();
        if (q == null) {
            return;
        }
        setBusy(true);
        resultLabel.getStyleClass().remove("error");
        resultLabel.setText(q.title() + " çalışıyor…");
        Background.run("report-" + q.no(), () -> reports.run(q), result -> render(q, result),
                () -> setBusy(false));
    }

    // ------------------------------------------------------------------

    private void showQuery(AnalyticQuery q) {
        questionLabel.setText(q == null ? "" : q.question());
        sqlArea.setText(q == null ? "" : q.sql());
        table.getColumns().clear();
        table.getItems().clear();
        resultLabel.setText("Çalıştır'a basın.");
    }

    private void render(AnalyticQuery q, QueryResult result) {
        if (queryBox.getValue() != q) {
            return;                                      // bu arada başka sorgu seçildi
        }
        table.getColumns().clear();
        for (int i = 0; i < result.columns().size(); i++) {
            final int index = i;
            TableColumn<List<String>, String> column = new TableColumn<>(result.columns().get(i));
            column.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().get(index)));
            if (result.numeric().get(i)) {
                column.getStyleClass().add("number");
            }
            column.setPrefWidth(Math.max(90, Math.min(260, result.columns().get(i).length() * 11)));
            table.getColumns().add(column);
        }
        table.setItems(FXCollections.observableArrayList(result.rows()));
        resultLabel.setText(q.title() + " · " + result.rows().size() + " satır · " + result.elapsedMs() + " ms");
    }

    private void setBusy(boolean busy) {
        runButton.setDisable(busy);
        queryBox.setDisable(busy);
    }
}
