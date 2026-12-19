package koikoi.core.user;

/** 底部分頁項目。 */
public enum MenuItem {
    EXPLORE("探索", "/"),
    MY_EVENTS("我的活動", "/me/events"),
    MANAGE("管理", "/manage"),
    PROFILE("個人檔案", "/me/profile");

    private final String label;
    private final String path;

    MenuItem(String label, String path) {
        this.label = label;
        this.path = path;
    }

    public String getLabel() {
        return label;
    }

    public String getPath() {
        return path;
    }
}
