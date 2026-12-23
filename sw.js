const CACHE_NAME = 'panel-shell-v3';

const SHELL_ASSETS = [
  './',
  './index.html',
  './styles.css',
  './app.js',
  './reader.js',
  './favicon.png',
  './data/catalog.js',
  './manifest.webmanifest',
  './assets/avatars/spidey.svg',
  './assets/avatars/batman.svg',
  './assets/avatars/superman.svg',
  './assets/avatars/wonder_woman.svg',
  './assets/avatars/doom.svg',
  './assets/avatars/wolverine.svg',
  './assets/avatars/scarlet_witch.svg',
  './assets/avatars/ironman.svg',
  './assets/avatars/hellboy.svg',
  './assets/avatars/invincible.svg',
  './core/tokens.css',
  './core/tokens.js',
  './core/file-validation.js',
  './core/archive.js',
  './core/metadata.js',
  './core/progress.js',
  './core/sync.js',
  './core/ui-components.js',
  './core/index.js',
  './core/worker/archive-worker.js',
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then(async (cache) => {
      await Promise.allSettled(
        SHELL_ASSETS.map((url) => cache.add(new Request(url, { cache: 'reload' })))
      );
    }).then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(
        keys
          .filter((key) => key !== CACHE_NAME)
          .map((key) => caches.delete(key))
      )
    ).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;

  let url;
  try {
    url = new URL(req.url);
  } catch {
    return;
  }

  if (url.origin !== self.location.origin) return;
  if (url.protocol !== 'http:' && url.protocol !== 'https:') return;

  if (req.mode === 'navigate') {
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res && res.ok) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(req, copy)).catch(() => {});
          }
          return res;
        })
        .catch(() => caches.match('./index.html').then((cached) => cached || caches.match('./')))
    );
    return;
  }

  event.respondWith(
    caches.match(req).then((cached) => {
      if (cached) return cached;
      return fetch(req).then((res) => {
        if (res && res.ok && res.type === 'basic') {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(req, copy)).catch(() => {});
        }
        return res;
      });
    })
  );
});
