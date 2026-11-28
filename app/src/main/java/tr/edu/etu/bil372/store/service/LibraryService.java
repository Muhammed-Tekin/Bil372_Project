package tr.edu.etu.bil372.store.service;

import java.sql.SQLException;
import java.util.List;

import tr.edu.etu.bil372.store.db.Session;
import tr.edu.etu.bil372.store.model.LibraryItem;
import tr.edu.etu.bil372.store.repository.LibraryRepository;

/** Kütüphane listesi (FR-06). Oyun başlatma ve bitirme PlayService'tedir. */
public class LibraryService {

    private final LibraryRepository library = new LibraryRepository();

    public List<LibraryItem> items() throws SQLException {
        return library.items(Session.current().connection());
    }
}
