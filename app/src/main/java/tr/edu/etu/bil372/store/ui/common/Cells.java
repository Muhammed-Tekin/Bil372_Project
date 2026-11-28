package tr.edu.etu.bil372.store.ui.common;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;

import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.control.Button;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/**
 * Tablo sütunları için kısa yollar. Para ve sayı sütunları değeri kendi türünde tutar
 * (BigDecimal, Long); böylece başlığa tıklayınca sayısal sıralanır, ekranda ise Türkçe
 * biçimde ("1.234,50 TL", "12.345") görünür.
 */
public final class Cells {

    private Cells() {
    }

    public static <S> void text(TableColumn<S, String> column, Function<S, String> value) {
        column.setCellValueFactory(c -> new SimpleStringProperty(value.apply(c.getValue())));
    }

    public static <S> void money(TableColumn<S, BigDecimal> column, Function<S, BigDecimal> value) {
        column.setCellValueFactory(c -> new SimpleObjectProperty<>(value.apply(c.getValue())));
        column.setCellFactory(col -> new FormattedCell<>(Formats::money));
    }

    public static <S> void count(TableColumn<S, Long> column, Function<S, Long> value) {
        column.setCellValueFactory(c -> new SimpleObjectProperty<>(value.apply(c.getValue())));
        column.setCellFactory(col -> new FormattedCell<>(Formats::count));
    }

    /** Zaten yüzde olan değerler (12,5 → "%12,5"). */
    public static <S> void percent(TableColumn<S, BigDecimal> column, Function<S, BigDecimal> value) {
        column.setCellValueFactory(c -> new SimpleObjectProperty<>(value.apply(c.getValue())));
        column.setCellFactory(col -> new FormattedCell<>(Formats::percent));
    }

    /**
     * Satır başına düğmeler. buttons satır için gösterilecek düğmeleri döndürür (boş liste:
     * düğme yok). Düğmeler her çizimde yeniden kurulur; küçük tablolar içindir.
     */
    public static <S> void buttons(TableColumn<S, S> column, Function<S, List<Button>> buttons) {
        column.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));
        column.setSortable(false);
        column.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(S row, boolean empty) {
                super.updateItem(row, empty);
                if (empty || row == null) {
                    setGraphic(null);
                    return;
                }
                List<Button> list = buttons.apply(row);
                setGraphic(list.isEmpty() ? null : new HBox(6, list.toArray(new Button[0])));
            }
        });
    }

    /** Tek bir düğme: metin ve tıklanınca çalışacak iş. */
    public static Button button(String text, Runnable action) {
        Button b = new Button(text);
        b.setOnAction(e -> action.run());
        return b;
    }

    /** Özet kartı: büyük değer, altında açıklama (profil, satış raporları). */
    public static VBox stat(String label, String value) {
        Label v = new Label(value);
        v.getStyleClass().add("stat-value");
        Label l = new Label(label);
        l.getStyleClass().add("muted");
        VBox box = new VBox(2, v, l);
        box.getStyleClass().add("stat-card");
        return box;
    }

    private static final class FormattedCell<S, T> extends TableCell<S, T> {
        private final Function<T, String> format;

        FormattedCell(Function<T, String> format) {
            this.format = format;
        }

        @Override
        protected void updateItem(T value, boolean empty) {
            super.updateItem(value, empty);
            setText(empty || value == null ? null : format.apply(value));
        }
    }
}
