// 目前只處理推播；離線殼層留到 M2（APP-03）
self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (event) => event.waitUntil(self.clients.claim()));

self.addEventListener("push", (event) => {
  const { title, body, url } = event.data.json();
  // iOS 規定每則推播都要顯示，不然會收回權限
  event.waitUntil(self.registration.showNotification(title, { body, tag: url, data: url, icon: "/icon.png" }));
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  const url = event.notification.data;
  event.waitUntil((async () => {
    const [client] = await self.clients.matchAll({ type: "window" });
    if (!client) return self.clients.openWindow(url);
    await client.focus();
    return client.navigate(url);
  })());
});
