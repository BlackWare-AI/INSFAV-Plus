# INSFAV Plus 1.2.1 — Favorites and original HD archive

- HD Viewer now has a centered 30px favorite star. Its unselected outline uses the same white text token as Add List; its selected fill and stroke use the exact shared danger token as Delete List.
- The bottom navigation includes a Favorites filter beside the search field, retaining the existing Information control and equal touch-target sizing.
- Favorite usernames persist locally and are included in the standard JSON export/import. Favorite-only backups are supported.
- Holding a matrix avatar for three seconds adds that account to favorites, shows the existing red confirmation treatment, and requests its original HD profile image.
- Original, unprocessed HD image bytes are archived in the selected `.thumbnails/HDarchive` folder. Full SHA-256 content names prevent duplicates; changed profile images retain prior versions.
- Archive writes use a temporary sidecar, byte verification and final-name verification so interrupted writes do not leave a partial archive entry. Queued archive work is not cancelled by immediately unfavoriting.
- No account-wide background scan is introduced. Archive retrieval happens only when opening a favorite in HD Viewer or explicitly favoriting an account from the matrix.
- Regression coverage now checks favorite toggle commands, exact shared palette colors, Favorites navigation, three-second matrix hold, original-byte archive behavior, duplicate suppression, version history and JSON round-tripping.
