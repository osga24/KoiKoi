package koikoi.core.repository;

import java.util.List;
import java.util.Optional;

import koikoi.core.unit.Unit;

public interface UnitRepository extends Repository<String, Unit> {
    /** 全部單位（含停用），依名稱排序。 */
    List<Unit> findAll();

    Optional<Unit> findByName(String name);

    String nextId();
}
