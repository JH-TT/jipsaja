// 온라인이면 새 파일을 받고, 오프라인이면 마지막으로 받은 파일을 보여 준다.
const CACHE = 'jipsaja-v7';
const SHELL = ['./', 'style.css', 'map.css', 'app.js', 'loans.js', 'homes.js', 'ai.js', 'rebuild.js', 'pins.js', 'map.js', 'vendor/maplibre-gl.css', 'vendor/maplibre-gl.mjs', 'vendor/maplibre-gl-worker.mjs', 'engine.js', 'manifest.webmanifest', 'icon-180.png', 'icon-192.png'];
self.addEventListener('install', e => e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL)).then(() => self.skipWaiting())));
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', e => {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin) return;
  e.respondWith(fetch(e.request).then(res => {
    if (res.ok) {
      const copy = res.clone();
      e.waitUntil(caches.open(CACHE).then(c => c.put(e.request, copy)));
    }
    return res;
  }).catch(async () => (await caches.match(e.request)) ?? Response.error()));
});
