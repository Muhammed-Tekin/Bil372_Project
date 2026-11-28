package tr.edu.etu.bil372.store.ui.common;

import java.util.concurrent.Callable;
import java.util.function.Consumer;

import javafx.concurrent.Task;

/**
 * Veritabanı işlerini arka planda çalıştırır; arayüz donmaz (docs/14, "ui").
 * Sonuç ve hata JavaFX uygulama thread'inde işlenir; hata DbErrors mesajıyla gösterilir.
 */
public final class Background {

    private Background() {
    }

    /**
     * @param name      thread adı (log ve hata ayıklama için)
     * @param work      arka planda çalışacak iş
     * @param onSuccess iş bitince sonuçla çağrılır
     * @param onFinally başarı ya da hatadan sonra çağrılır (ör. düğmeleri tekrar açmak için); null olabilir
     */
    public static <T> void run(String name, Callable<T> work, Consumer<T> onSuccess, Runnable onFinally) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(e -> {
            if (onFinally != null) {
                onFinally.run();
            }
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(e -> {
            if (onFinally != null) {
                onFinally.run();
            }
            Alerts.error(task.getException());
        });
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }
}
