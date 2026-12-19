package koikoi.core.user;

import koikoi.core.unit.Unit;

/** 系統管理員：全部允許。 */
public class AdminRole extends Role {
    @Override
    public boolean permits(Action action, Unit unit) {
        return true;
    }
}
