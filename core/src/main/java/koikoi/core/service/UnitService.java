package koikoi.core.service;

import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import koikoi.core.audit.AuditLog;
import koikoi.core.auth.Identity;
import koikoi.core.auth.IdentityResolver;
import koikoi.core.csv.UnitMemberImporter;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.ValidationException;
import koikoi.core.repository.MemberRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.repository.UnitRepository;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;
import koikoi.core.unit.UnitType;
import koikoi.core.user.Action;
import koikoi.core.user.OrganizerRole;
import koikoi.core.user.User;

/** 單位與主辦者指派（管理員後台）。 */
public class UnitService {
    /** 匯入時新建單位的代表色。 */
    static final String DEFAULT_COLOR = "#e8743b";

    private final UnitRepository units;
    private final MemberRepository members;
    private final TransactionRunner tx;
    private final IdentityResolver identities;
    private final AuditLog audit;
    private final Clock clock;

    public UnitService(UnitRepository units, MemberRepository members, TransactionRunner tx,
            IdentityResolver identities, AuditLog audit, Clock clock) {
        this.units = units;
        this.members = members;
        this.tx = tx;
        this.identities = identities;
        this.audit = audit;
        this.clock = clock;
    }

    /** 所有單位（含停用），依名稱排序。 */
    public List<Unit> all() {
        return units.findAll();
    }

    /** 管理員後台的單位列表（含停用）。 */
    public List<Unit> all(User operator) {
        operator.require(Action.MANAGE_UNITS, null);
        return all();
    }

    /** 公開的單位列表：只有啟用中的單位。 */
    public List<Unit> active() {
        return all().stream().filter(Unit::isActive).toList();
    }

    public Unit find(String unitId) {
        return units.findById(unitId).orElseThrow(() -> new NotFoundException("找不到單位"));
    }

    /** 我負責的單位：管理員為全部單位。 */
    public List<Unit> managedUnits(User user) {
        if (user.isAdmin()) {
            return all();
        }
        return user.getRoles().stream()
                .filter(OrganizerRole.class::isInstance)
                .map(r -> ((OrganizerRole) r).getUnit())
                .toList();
    }

    public Unit create(User operator, String name, UnitType type, String description, String color) {
        operator.require(Action.MANAGE_UNITS, null);
        return tx.inTransaction(() -> {
            requireUniqueName(name, null);
            Unit unit = new Unit(units.nextId(), name, type, description, color, true, now());
            units.save(unit);
            return unit;
        });
    }

    public void update(User operator, String unitId, String name, UnitType type, String description, String color) {
        operator.require(Action.MANAGE_UNITS, null);
        tx.inTransaction(() -> {
            Unit unit = find(unitId);
            requireUniqueName(name, unitId);
            unit.update(name, type, description, color);
            units.save(unit);
        });
    }

    /** 停用的單位不能再建立活動，既有活動與紀錄保留。 */
    public void setActive(User operator, String unitId, boolean active) {
        operator.require(Action.MANAGE_UNITS, null);
        tx.inTransaction(() -> {
            Unit unit = find(unitId);
            unit.setActive(active);
            units.save(unit);
        });
    }

    public List<UnitMember> members(User operator, String unitId) {
        operator.require(Action.MANAGE_UNITS, null);
        return members.membersOf(unitId);
    }

    /** 以信箱指派主辦者，可以早於對方第一次登入。 */
    public void addMember(User operator, String unitId, String email) {
        operator.require(Action.MANAGE_UNITS, null);
        String normalized = identities.resolve(email)
                .orElseThrow(() -> new ValidationException("請輸入學校信箱")).email();
        tx.inTransaction(() -> {
            Unit unit = find(unitId);
            if (members.exists(unit.getId(), normalized)) {
                throw new ValidationException("此信箱已經是主辦者");
            }
            members.add(new UnitMember(unit.getId(), normalized, operator.getId(), now()));
            audit.append(operator, "ASSIGN_ORGANIZER", unit.getId(), normalized);
        });
    }

    public void removeMember(User operator, String unitId, String email) {
        operator.require(Action.MANAGE_UNITS, null);
        String normalized = identities.resolve(email).map(Identity::email).orElse(email);
        tx.inTransaction(() -> {
            if (!members.exists(unitId, normalized)) {
                throw new NotFoundException("找不到此主辦者");
            }
            members.remove(unitId, normalized);
            audit.append(operator, "REMOVE_ORGANIZER", unitId, normalized);
        });
    }

    /**
     * 批次匯入單位與主辦者：先檢查整份檔案，全部正確才在同一個交易內寫入。
     * 單位已存在就沿用，主辦者已在該單位就略過，所以重複匯入結果相同。
     *
     * @return 新增的主辦者數
     */
    public int importMembers(User operator, InputStream csv) {
        operator.require(Action.MANAGE_UNITS, null);
        List<UnitMemberImporter.Row> rows = new UnitMemberImporter(identities).read(csv);
        return tx.inTransaction(() -> {
            int added = 0;
            for (UnitMemberImporter.Row row : rows) {
                Unit unit = units.findByName(row.unitName()).orElseGet(() -> {
                    Unit created = new Unit(units.nextId(), row.unitName(), row.type(), "", DEFAULT_COLOR, true, now());
                    units.save(created);
                    return created;
                });
                if (!members.exists(unit.getId(), row.email())) {
                    members.add(new UnitMember(unit.getId(), row.email(), operator.getId(), now()));
                    added++;
                }
            }
            audit.append(operator, "IMPORT_MEMBERS", "", rows.size() + " 列，新增 " + added + " 位主辦者");
            return added;
        });
    }

    private void requireUniqueName(String name, String exceptId) {
        units.findByName(name == null ? "" : name.strip())
                .filter(u -> !u.getId().equals(exceptId))
                .ifPresent(u -> {
                    throw new ValidationException("已經有同名的單位");
                });
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
