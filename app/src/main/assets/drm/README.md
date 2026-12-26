Страница дизайна DRM. Собрана из `web/packages/drm` ветки `lg-tizen` (папка `web`):

    node packages/drm/build-android.mjs <папка app/src/main/assets/drm>

Руками `drm.js` не править. Что уходит через порт в приложение и обратно: `src/android/protocol.ts` там и `DrmProtocol.kt` здесь.
