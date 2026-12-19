package koikoi.core.repository;

import java.util.Optional;

/** 資料存取介面。{@code core} 只認得介面，不認得資料庫；單元測試可以用記憶體版實作。 */
public interface Repository<K, T> {
    Optional<T> findById(K id);

    /** 新增或更新。 */
    void save(T item);

    void delete(K id);
}
