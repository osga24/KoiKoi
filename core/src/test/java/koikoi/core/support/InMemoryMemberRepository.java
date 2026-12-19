package koikoi.core.support;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import koikoi.core.repository.MemberRepository;
import koikoi.core.repository.UnitRepository;
import koikoi.core.unit.Unit;
import koikoi.core.unit.UnitMember;

public class InMemoryMemberRepository implements MemberRepository {
    public final Set<String> admins = new HashSet<>();
    public final List<UnitMember> members = new ArrayList<>();
    private final UnitRepository units;

    public InMemoryMemberRepository(UnitRepository units) {
        this.units = units;
    }

    @Override
    public boolean isAdmin(String email) {
        return admins.contains(email);
    }

    @Override
    public List<Unit> unitsOf(String email) {
        return members.stream().filter(m -> m.email().equals(email))
                .map(m -> units.findById(m.unitId()).orElseThrow())
                .toList();
    }

    @Override
    public List<UnitMember> membersOf(String unitId) {
        return members.stream().filter(m -> m.unitId().equals(unitId)).toList();
    }

    @Override
    public boolean exists(String unitId, String email) {
        return members.stream().anyMatch(m -> m.unitId().equals(unitId) && m.email().equals(email));
    }

    @Override
    public void add(UnitMember member) {
        members.add(member);
    }

    @Override
    public void remove(String unitId, String email) {
        members.removeIf(m -> m.unitId().equals(unitId) && m.email().equals(email));
    }
}
