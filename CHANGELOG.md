# Changelog

## 1.2.2 (build 31)

- Added a persistent scrollbar style choice in Settings: the existing Plus scrollbar remains the default, with the compact INSFAV scrollbar available as an alternative.
- Added native and browser-preview regression coverage for style selection, saved preference restoration, packaged web assets and the CSS-only protruding grip.
- Stabilized offline WebView DOM-storage durability verification across activity recreation and process restart.

## 1.2.1 (build 30)

- Reduced matrix avatar favorite long-press from three seconds to one second for touch, mouse and pen input.
- Raised the inward red-heart confirmation into an isolated top layer above the avatar image so it remains visibly on top.
- Added browser and Android emulator regression checks for the one-second threshold and heart/image stacking order.
- Added a visible multi-outline heart ripple that contracts inward above the matrix avatar before the filled red heart appears.

## 1.2.1 (build 29)

- Fixed matrix avatar long-press on Android WebView by handling native touch events directly; mouse and pen long-press support remains.
- Preserved normal avatar tap-to-open behavior while preventing the post-hold click from opening the HD Viewer.
- Added Android emulator instrumentation that holds a real WebView touch for three seconds and verifies native favorite persistence and the inward red-heart confirmation.

## 1.2.1 (build 28)

- Replaced the favorite stars with rounded heart icons while preserving the existing white/red states and stroke weights.
- Enlarged the HD Viewer heart to 40px and moved it 20px upward.
- Reworked matrix long-press handling for real touch events and added an inward-growing red heart confirmation, including reduced-motion support.
- Added a lightweight 10%-opacity, 1px-blurred placeholder treatment only for pending avatars entering from the active fast-scroll direction; loaded images and normal-speed scrolling are unaffected.
- Updated browser and matrix regression tests for heart geometry/colors, real touch long-press and directional placeholder behavior.

## 1.2.1 (build 27)

- Added persistent favorite accounts, JSON backup/restore support, HD Viewer star and Favorites filter.
- Added three-second matrix avatar hold to favorite and archive the original HD profile image.
- Added verified, duplicate-safe original HD image history under `.thumbnails/HDarchive`; unfavoriting never deletes archived files.
- Unified favorite-star colors with the existing palette: unselected white (`--text`), selected red (`--danger`).
- Improved crash-safe archive writes and added native archive, JSON, browser UI, media-viewer and matrix long-press regression coverage.

- HD Viewer gains a 30 px favorite star; favorite usernames persist locally and are included in the standard JSON export/import.
- Matrix avatars keep their normal tap behavior and existing press feedback. Holding an avatar for three seconds adds that account to favorites, shows a brief red confirmation animation, and fetches its original HD profile image for archiving.
- Favorited accounts are available through the red star beside the main search field. The filter shows only saved favorites.
- Original, unmodified HD profile bytes are stored under the selected `.thumbnails/HDarchive` folder. Content-hash filenames prevent duplicate copies while retaining older versions when a profile photo changes.
- Removing an account from favorites never deletes its archived images. Archive downloads occur only when a favorite is opened in HD Viewer or explicitly added from the matrix; no account-wide background scan is introduced.

## 1.2.0 (build 26)

- Önceki 256×256 WebP profil görselleri, yeni görsel doğrulandıktan sonra `.thumbnails/Archive` klasörüne değiştirilmeden arşivlenir. Arşiv, aynı hesabın her eski görselini ayrı dosya olarak tutar.
- Uygulama içi açılış logosu ve yükleme animasyonu kaldırıldı; başlangıç hatası için kurtarma seçenekleri korundu.
- Arayüz renkleri, arka plan, yüzey, kenarlık, metin, vurgu ve uyarı amaçlarına göre ortak palet değişkenlerinde birleştirildi.

## 1.1.16 (build 19)

- HD önbelleği ve gerçek thumbnail SHA-256 doğrulamasıyla tekrarlanan indirme/dönüşümleri atlama.
- Uygulamaya özel GitHub Release kontrolü, kalıcı otomatik güncelleme tercihleri, incelenebilir yayın notları ve not geçmişi.
- Kurulum öncesinde seçilen klasöre doğrulanan şifreli uygulama verisi yedeği; başarısız yedekte kurulumu durdurma.
- Görünür dört rakamlı PIN kutuları ve eski uzun parolalı yedekleri açma desteği.
- Aynı konumda AMOLED Legacy/YTDLnis seçim penceresi ve diğer INSFAV uygulamasının GitHub bağlantısı.

## 1.1.6 (build 8)

Thumbnail Fetcher processes eligible missing profiles newest-first, from the
bottom of the source favorites. Completed images and explicit retry history
are preserved. Like Thumb Fetcher 0.5.0, bulk retrieval starts on the requested
profile without waiting for unrelated homepage session proof. Actual cookie,
login, challenge and rate-limit barriers still stop work.

## 1.1.5 (build 7)

Make the fixed scroll ball translucent with very light background blur. A tap
reveals it; after three seconds idle it slides halfway off the right edge.
Arrow visibility also increases to three seconds; the 250ms drag hold remains.
All six basic settings cards now use the approved compact Total / Unique card
size. The copy button is positioned inside its card without increasing its row.

## 1.1.4 (build 6)

Give all six basic settings information cards equal dimensions, matching the
tallest Matched Images / Missing Images row without fixed-height text clipping.

## 1.1.3 (build 5)

Enlarge and extend the Missing Images copy icon downward while preserving the
existing card, count, label and button dimensions.

## 1.1.2 (build 4)

Show the view-mode selector directly in a labeled settings box, without an
expandable section. One tap opens the existing List / 2–5 column choices.

## 1.1.1 (build 3)

Restore the original person placeholder, enlarged inside the existing avatar.
Replace the scrollbar marker with a fixed gray/black ball that remains visible
and easy to grab; its rail stays invisible. The 250ms hold and list layout remain.

## 1.1.0 (build 2)

Folder chevrons point down when collapsed and up when expanded.

Overlay scroll arrows and thumb slide/fade after 440ms idle, with a 250ms drag
hold and no protruding grip. Settings begin with persistent list or
2/3/4/5-column square matrix views,
usernames below images, and a language selector in the upper-right toolbar.
Cold process startup and stale service intents leave retrieval paused until an
explicit start/resume; completed work and pending accounts are preserved.

## 1.0.0 (build 1)

Initial independent INSFAV Plus package. Larger 60px avatars and consistent 65px
virtual rows; safer profile classification, retry and system timeout handling;
durable incremental image metadata and batched snapshots; event-driven broker;
bounded shared encoded-image streams; cancellable 256-record scan checkpoints after a measured 256/512 comparison;
English/Turkish presentation, consolidated settings and diagnostics; explicit
authenticated migration of original INSFAV settings. Source files remain intact.

1.1.0 / build 2 is published as a verified signed release; see
`docs/verification/release-1.1.0.json` for its source, CI and checksum records.

Owner review: preserve conservative 45-second profile deadlines after offline
15/30/45 comparison; validate all unflushed successful metadata on recovery;
provide visible full account text without increasing row height; warn about
relative orphan classification and block it when collections are unloaded. The
owner-provided Plus logo supplies launcher, splash and README branding. Application
information keeps its metadata and actions without displaying the launcher image.

Language and account-outcome selection now use the shared AMOLED web modal in
place of platform select popups, with selected checkmarks, keyboard navigation,
focus restoration, 48px touch targets and scrollable options at large text sizes.
