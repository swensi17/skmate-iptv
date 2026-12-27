Страница дизайна DRM. Собрана из `web/packages/drm` ветки `lg-tizen` (папка `web`):

    node packages/drm/build-android.mjs <папка app/src/main/assets/drm>

Руками `drm.js` не править. Что уходит через порт в приложение и обратно: `src/android/protocol.ts` там и `DrmProtocol.kt` здесь.

`page.json`: номер страницы и моста, те же числа в `DrmSite.kt` (`DRM_PAGE`, `DRM_BRIDGE`). Поверх встроенной приложение ставит `drm.js` новее с https://skmate.uz/lite/android/, если он подписан; подписывает `web/packages/drm/sign-android.mjs`. Сообщения через порт изменились так, что старая страница с новым приложением (или наоборот) не поймут друг друга: номер моста поднять с обеих сторон.
