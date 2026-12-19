package koikoi.core.user;

import koikoi.core.unit.Unit;

/** 單位主辦者：只允許自己單位的活動相關操作。 */
public class OrganizerRole extends Role {
    private final Unit unit;

    public OrganizerRole(Unit unit) {
        this.unit = unit;
    }

    @Override
    public boolean permits(Action action, Unit target) {
        return action.isUnitScoped() && unit.equals(target);
    }

    public Unit getUnit() {
        return unit;
    }
}
