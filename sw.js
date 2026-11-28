const CACHE_NAME = 'king-shryan-v4';
const ASSETS = [
  './',
  './index.html',
  './manifest.json',
  './catalog.json',
  './css/main.css',
  './css/player.css',
  './css/themes.css',
  './js/app.js',
  './icon-192(2).png',
  './icon-512(2).png'
];

self.addEventListener('install', (e) => {
  self.skipWaiting();
  e.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(ASSETS))
  );
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys().then((keys) => Promise.all(
      keys.map((key) => key !== CACHE_NAME ? caches.delete(key) : Promise.resolve())
    ))
  );
  self.clients.claim();
});

self.addEventListener('fetch', (e) => {
  e.respondWith(
    caches.match(e.request).then((response) => response || fetch(e.request))
  );
});
