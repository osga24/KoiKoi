package koikoi.core.user;

/** 需要權限的操作。{@code unitScoped} 的操作可以交給單位主辦者。 */
public enum Action {
    EDIT_EVENT(true),
    CHECK_IN(true),
    VIEW_GUESTS(true),
    POST_ANNOUNCEMENT(true),
    MANAGE_UNITS(false);

    private final boolean unitScoped;

    Action(boolean unitScoped) {
        this.unitScoped = unitScoped;
    }

    public boolean isUnitScoped() {
        return unitScoped;
    }
}
