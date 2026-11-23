package tr.edu.etu.bil372.store.ui.common;

import javafx.scene.control.Alert;
import tr.edu.etu.bil372.store.db.DbErrors;

/** Kullanıcıya hata ve bilgi mesajı gösterme. */
public final class Alerts {

    private Alerts() {
    }

    /** Hatayı DbErrors ile Türkçe mesaja çevirip gösterir. */
    public static void error(Throwable error) {
        Alert alert = new Alert(Alert.AlertType.ERROR, DbErrors.message(error));
        alert.setHeaderText(null);
        alert.setTitle("Hata");
        alert.showAndWait();
    }

    public static void info(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message);
        alert.setHeaderText(null);
        alert.setTitle("Bilgi");
        alert.showAndWait();
    }
}
