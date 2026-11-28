package tr.edu.etu.bil372.store.ui.common;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javafx.concurrent.Task;

/**
 * Veritabanı işlerini arka planda çalıştırır; arayüz donmaz (docs/14, "ui").
 * Sonuç ve hata JavaFX uygulama thread'inde işlenir; hata DbErrors mesajıyla gösterilir.
 *
 * <p>Bütün işler tek bir arka plan thread'inde sırayla çalışır (K-10). Oturumun tek bir
 * bağlantısı var ve transaction durumu bağlantıya ait: iki iş aynı anda çalışsaydı biri
 * ötekinin transaction'ına girebilir, hata verirse onu "current transaction is aborted"
 * durumuna düşürebilirdi. Bu yüzden oturum bağlantısını kullanan her iş buradan geçmeli.
 */
public final class Background {

    /** Tek, daemon arka plan thread'i; uygulama kapanınca kendiliğinden biter. */
    private static final ExecutorService DB_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "db-worker");
        thread.setDaemon(true);
        return thread;
    });

    private Background() {
    }

    /**
     * @param name      işin adı (log ve hata ayıklama için)
     * @param work      arka planda çalışacak iş
     * @param onSuccess iş bitince sonuçla çağrılır
     * @param onFinally başarı ya da hatadan sonra çağrılır (ör. düğmeleri tekrar açmak için); null olabilir
     */
    public static <T> void run(String name, Callable<T> work, Consumer<T> onSuccess, Runnable onFinally) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                Thread current = Thread.currentThread();
                String previousName = current.getName();
                current.setName("db-worker: " + name);
                try {
                    return work.call();
                } finally {
                    current.setName(previousName);
                }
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
        DB_EXECUTOR.execute(task);
    }
}
