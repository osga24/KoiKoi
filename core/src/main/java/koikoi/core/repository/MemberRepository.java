package koikoi.core.repository;

import java.util.List;

import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;

/** 管理員與單位主辦者的指派，都以信箱為準。 */
public interface MemberRepository {
    /** 包含環境變數設定的初始管理員。 */
    boolean isAdmin(String email);

    /** 此信箱擔任主辦者的單位。 */
    List<Unit> unitsOf(String email);

    List<UnitMember> membersOf(String unitId);

    boolean exists(String unitId, String email);

    void add(UnitMember member);

    void remove(String unitId, String email);
}
