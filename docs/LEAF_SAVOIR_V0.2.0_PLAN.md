# LeafSavoir 0.2.0 — Collect, organize and distribute

## Product goal

Make LeafSavoir the personal collection hub of LeafVibe: capture material from Android, organize it into durable collections, then share selected items with another app or export them.

Keep the existing native Android stack: Kotlin, Jetpack Compose, Material 3, minSdk 26, JDK 17 and the current GitHub Actions APK workflow. Do not migrate to Flutter or introduce a server requirement.

## Core user journey

1. Capture: copy text in another app and paste it into LeafSavoir; use Android Share to send text, one or several images, PDFs and other documents to LeafSavoir; import files with the system document picker; optionally accept rich content pasted into an editor.
2. Organize: create a collection or note, add a title, description, tags, source URL, date and optional subject; reorder items; preview text, images and document metadata; keep original files rather than flattening everything into text.
3. Distribute: select one or several items, choose a destination app, and share compatible MIME types through Android Sharesheet / ACTION_SEND or ACTION_SEND_MULTIPLE. Where a destination supports only text, offer a clear text/link export fallback rather than pretending to transfer an unsupported attachment.
4. Preserve: save locally first, support export/import backup, and make the app usable offline.

## Feature priorities

### P0 — Reliable capture and collection
- Receive ACTION_SEND and ACTION_SEND_MULTIPLE for text, image/*, application/pdf and generic application/* content.
- Handle incoming Intent.EXTRA_TEXT, EXTRA_STREAM, ClipData and content:// URIs, including temporary URI read grants.
- Add an explicit Paste action for clipboard text and rich-content paste where supported by the Compose version.
- Add an Android Open Document picker for multiple files; persist URI permissions when supported, otherwise copy the selected content into app-private storage.
- Build a collection editor with mixed content blocks: text, image, document attachment and web link.
- Preserve MIME type, display name, size, source URI/URL, import timestamp and a stable unique ID.
- Avoid duplicate imports using URI plus metadata/hash where practical; allow intentional duplicate copies.
- Add preview, rename, remove-from-collection and delete-original-local-copy as distinct actions with confirmation.
- Keep a clear empty state and import error/retry feedback.

### P1 — Leaf app launcher tiles and routing
- Add a customizable “Mes applications Leaf” section with tiles that can be added, removed, reordered, renamed locally and assigned an icon/accent.
- Discover installed Leaf apps by explicit package IDs configured in one registry; show install/open status and a safe install/help link when absent.
- Tile rename changes only the LeafSavoir shortcut label, not the Android package's real app label.
- Removing a tile removes only the shortcut from LeafSavoir; it must never uninstall the target app.
- A separate “Désinstaller” action may open Android's system uninstall confirmation/settings flow. Android does not permit silent uninstall for ordinary apps.
- Share content to an installed destination with ACTION_SEND / ACTION_SEND_MULTIPLE and the correct MIME type. Show only destinations that can accept the selected content.
- Share/export an APK only when the APK file is actually available to LeafSavoir (user-selected APK or app-owned backup); do not imply that Android exposes every installed APK for arbitrary extraction.
- Support renaming, sharing and deleting user-created app tiles. Confirm destructive actions.

### P2 — Search, safety and portability
- Search titles, body text, tags, filenames and source URLs; filter by content type and subject.
- Favorites, recent items, pinned collections, tags and multi-select bulk actions.
- Local backup/restore to a user-selected folder (ZIP plus manifest and media files); never overwrite without confirmation.
- Storage usage view, missing-file detection and cleanup of orphaned imported files.
- Optional export as PDF or a folder of original attachments; keep the original files unchanged.
- Basic accessibility: large tap targets, content descriptions, scalable text and dark/light Material 3 support.

## Suggested data model

- Collection(id, title, description, createdAt, updatedAt, sortOrder)
- CollectionItem(id, collectionId, kind, title, text, mimeType, displayName, localPath, contentUri, sourceUrl, sizeBytes, checksum, createdAt, sortOrder)
- AppTile(id, packageName, displayNameOverride, iconKey, accentKey, sortOrder, isVisible)
- Tag(id, label) and ItemTag(itemId, tagId)

Use a repository/data layer and Room for metadata. Copy imported files to app-private storage for dependable offline access; keep an optional original display URI for provenance. Use WorkManager only for longer background copy/index/export tasks. Keep large files out of the database.

## Android implementation notes

- Declare intent filters for text, images and documents, with appropriate MIME types and exported activity configuration.
- Process both ACTION_SEND and ACTION_SEND_MULTIPLE; do not assume every sender supplies the same extras.
- Use ContentResolver to read content:// streams. Never treat a content URI as a filesystem path.
- Use ACTION_OPEN_DOCUMENT / Activity Result APIs for file picking and persistable permissions where possible.
- Use Android Sharesheet with Intent.createChooser for outgoing transfers and grant read permissions for shared content URIs (FileProvider for app-owned files).
- Compose rich-content receive/paste support depends on the AndroidX Compose version; check the project's pinned dependencies before choosing Modifier.contentReceiver APIs.
- Respect scoped storage; no broad storage permission should be added for this workflow.
- APK/app tiles are shortcuts and routing entries, not a silent app-management tool. System-owned install/uninstall confirmation remains in Android.

## Acceptance checks for 0.2.0

- Share plain text from a browser into LeafSavoir and save it in a new collection.
- Share one image, multiple images and a PDF into LeafSavoir; reopen them after force-stop/reboot.
- Paste clipboard text into an existing collection item.
- Import multiple documents using the system picker.
- Select multiple saved items and share to a compatible installed app; verify the destination receives the real file URI and can open it.
- Create, rename, reorder, hide and delete app tiles without changing or uninstalling the actual target apps.
- Handle missing destination app, unsupported MIME type, denied URI access, duplicate import and low-storage errors gracefully.
- Build debug APK with the existing GitHub Actions workflow and install-test on a physical Android device.

## Delivery sequence

1. Audit current activity, manifest, Compose dependencies, persistence and existing share receiver before coding.
2. Implement incoming share and document import with durable local copies.
3. Implement mixed-content collections and local search.
4. Implement app tiles and MIME-aware multi-share.
5. Add backup/restore, regression tests and APK release.

## User-side verification

A physical-device check is required for clipboard behavior, image/PDF imports, cross-app URI permissions and actual app-to-app transfer. GitHub Actions success alone is not proof of those behaviors.
