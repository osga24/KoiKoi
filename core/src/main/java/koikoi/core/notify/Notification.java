package koikoi.core.notify;

/** 推播內容；{@code url} 是點開後前往的站內路徑。 */
public record Notification(String title, String body, String url) {
}
