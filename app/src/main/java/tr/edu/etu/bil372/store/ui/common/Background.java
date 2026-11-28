package tr.edu.etu.bil372.store.ui.common;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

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

    private static final Logger LOG = Logger.getLogger(Background.class.getName());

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

    /**
     * Uygulama kapanırken çağrılır: kuyruktaki işler bittikten sonra son işi çalıştırır
     * (ör. çalışan oyunun oturumunu yazıp bağlantıyı kapatmak, K-13) ve en çok
     * {@code timeoutSeconds} saniye bekler. Bekleme dolarsa ya da iş hata verirse yalnızca
     * log'a yazılır; kapanış engellenmez. Sonrasında yeni iş kabul edilmez.
     */
    public static void finish(String name, Runnable work, long timeoutSeconds) {
        Future<?> last = DB_EXECUTOR.submit(() -> {
            Thread.currentThread().setName("db-worker: " + name);
            work.run();
        });
        DB_EXECUTOR.shutdown();
        try {
            last.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            LOG.warning(() -> "Kapanış işi " + timeoutSeconds + " sn içinde bitmedi: " + name);
        } catch (ExecutionException e) {
            LOG.log(Level.WARNING, "Kapanış işi hata verdi: " + name, e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
