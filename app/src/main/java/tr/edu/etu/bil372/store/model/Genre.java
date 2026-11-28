package tr.edu.etu.bil372.store.model;

/** Oyun türü (genres tablosu). */
public record Genre(int genreId, String name) {

    @Override
    public String toString() {
        return name;
    }
}
