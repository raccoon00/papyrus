# Papyrus

Papyrus is an Android PDF reader for studying papers on tablets and foldable phones.

It watches folders on the device, identifies which PDFs look like papers, extracts
titles/authors/keywords, remembers duplicate copies, and keeps reading state and
tabs between launches.

**Status:** library, discovery, metadata enrichment, duplicate handling, viewer,
tabs, immersive reader controls, PDF links, in-app browser tabs, reference
pop-ups, numeric and author-year citation links, open-access reference
search/download, figure previews, text selection, yellow PDF highlighting,
highlight removal and external PDF opening are implemented.

![Library](docs/screenshots/library.png)
![Reader](docs/screenshots/reader.png)
![Reference popup](docs/screenshots/reference.png)

## Features

- **Automatic discovery** of PDFs in configurable folders. Defaults are
  `Download`, `Download/Telegram` and `Documents`; subfolders are recursive.
- **Paper identification** using content and layout, not folder names:
  arXiv/DOI identifiers, abstracts, index terms, reference sections, LaTeX
  producers, title/author layout, page count and non-paper signals such as
  book length, ISBNs, tables of contents and tickets/forms.
- **Local metadata extraction** with MuPDF; optional Tesseract OCR for scanned
  first pages.
- **Online metadata enrichment** from arXiv, Crossref and OpenAlex. Results are
  cached in Room and survive launches. Online enrichment can be disabled.
- **Duplicate copies** are detected by a normalized text fingerprint (so
  highlighted copies still match). The user chooses a copy once; the choice is
  remembered and can be changed from the paper menu.
- **Library** with full-width multiline titles, thumbnails from the first
  significant figure in the PDF (raster or vector), page-one fallback, colored
  keyword chips, gray authors, search, and recent-access / new-discovery
  ordering.
- **Reader** with continuous pages, finger-anchored pinch zoom (the content
  under the midpoint of your fingers stays under it while spreading, pinching,
  or dragging; one continuous gesture), one-finger horizontal panning when
  zoomed, fit-width mode (no horizontal scrolling when fitted), saved
  scroll/zoom state, and transient controls: the tab strip and bottom controls
  are hidden on open, revealed by tapping the center of the page, and hidden
  again when scrolling. The controls include a page slider for quick
  navigation. Folding or resizing keeps the content at the viewport center
  instead of snapping the page to its own center.
- **Tabs** in a vertical rail on the left side of the screen (including the
  reader overlay). Tabs can be closed by swiping left, pinned/unpinned by
  swiping right, and closed in bulk with **Close all** (pinned tabs stay open
  and have a pin indicator without changing their position). The library tab is always pinned at the top.
  Paper tabs and their pinned state are restored after a restart, but the app
  always starts on the library tab. Browser tabs and their pinned state are
  session-only.
- **In-app browser tabs** for web links. Browser tabs sit in the same vertical
  tab rail as papers and keep their own history while switching tabs. Each tab
  has back,
  forward, reload/stop, a URL bar, an error state and an open-in-system-browser
  fallback. HTTP as well as HTTPS links are supported; non-web schemes such as
  `mailto:` are handed to the system.
- **Links and references**: embedded PDF web links, reference URLs, online
  record links and Google Scholar searches open in in-app browser tabs; internal
  PDF links scroll within the document. Reference sections are extracted from
  the PDF and turned into tappable entries. In-text numeric citations like `[5]`
  and author-year citations like `(McGrath et al., 2021)` are clickable and open
  the matching reference or an ambiguity chooser. Repeated-year citations such
  as `(Kirby et al., 2008, 2014)`, suffix shorthand such as `2024b,a`, and
  narrative citations such as `McGrath et al. (2021)` are supported too. A reference
  pop-up shows the raw citation, offers a local-paper match when available, and
  automatically searches for an open-access copy when no local copy exists.
  When an open-access PDF is found, the dialog offers **Download and open**;
  otherwise it offers the online record and Google Scholar. Reference text URLs
  broken across PDF line wraps are repaired before opening. The paper being read
  is excluded from local matches.
- **Discovery report** with every scan decision, score and reason codes, plus a
  force-add action and JSON export.
- **Text selection and highlighting**: long-press a word to start a selection,
  drag to extend it by whole words, then choose **Highlight** or **Copy**. A
  magnifier above the finger shows the text and selection underneath it. The
  page stays fixed during a selection drag. Highlights are yellow PDF
  annotations written into the original file, so they survive restarts and
  appear in other PDF readers. Tap a yellow highlight to remove it after a
  confirmation. Tapping outside the selection cancels it. Selection is
  currently single-page.
- **External PDF opening**: Papyrus registers for `application/pdf` VIEW
  intents. Opening a PDF from Files, Downloads, Telegram or another app imports
  a private copy and opens it in a new tab. Android's chooser can make Papyrus
  the default PDF app; apps cannot force that selection.
- **Reader controls** start hidden, are revealed by tapping the center, and hide
  again on scroll. The zoom buttons preserve the content at the viewport
  center, and foldable viewport changes keep that same content in view instead
  of snapping the page back to its own center. Tab strip and bottom controls
  are fully opaque. The screen stays awake while a document is open.
- **Feedback**: a circular `!` button sits in the bottom-right of the library
  and reader controls. Tapping it opens a blurred modal with a message field;
  submitting opens a prefilled GitHub issue with the message, metadata of the
  currently open paper (title, authors, DOI/arXiv, filename), and app/device
  info when available. Reader feedback hides together with the other reader
  controls.
- **Logging** for USB debugging: `adb logcat -s PapyrusDiscovery:D PapyrusMetadata:D PapyrusLinks:D PapyrusReferences:D PapyrusCitations:D PapyrusReferenceSearch:D PapyrusBrowser:D PapyrusThumbs:D PapyrusZoom:D PapyrusSelection:D PapyrusHighlights:D`.

## Requirements

- Android 12 (API 31) or newer.
- "All files access" permission. Papyrus is designed for sideloaded /
  open-source distribution; `MANAGE_EXTERNAL_STORAGE` is not Play Store
  compatible.

## Building

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requirements for building: JDK 17+, Android SDK platform 36, build-tools 36,
Gradle wrapper 8.14.3. The MuPDF native library is included prebuilt in
`app/libs/fitz-1.28.5.aar` for `arm64-v8a` and `x86_64`.

Run unit tests:

```bash
./gradlew testDebugUnitTest
```

## Trying the test corpus

Push the sample PDFs to a watched folder:

```bash
adb shell mkdir -p /sdcard/Download/PapyrusTest
adb push pdf/papers /sdcard/Download/PapyrusTest/papers
adb push pdf/others /sdcard/Download/PapyrusTest/others
adb shell appops set io.github.raccoon00.papyrus MANAGE_EXTERNAL_STORAGE allow
```

Launch Papyrus. The automatic scan runs once per app launch; metadata enrichment
then runs in the background and is visible above the list. Use the toolbar
refresh button or Settings → "Rescan all files" for later scans.
`pdf/` is intentionally git-ignored (large/copyrighted test files).

### Actual result on the sample corpus

24 PDFs scanned; 8 paper files collapsed into **6 unique papers and 2 duplicate
pairs**; 16 documents rejected; 0 errors.

| Paper | Files | Metadata |
|---|---|---|
| Robust, scalable and fast bootstrap method for analyzing large scale data | `1504.02382v2.pdf` | arXiv + Crossref + OpenAlex |
| Estimation of KL Divergence: Optimal Minimax Rate | `1607.02653.pdf` | arXiv + Crossref + OpenAlex |
| Dynamic Chunking for End-to-End Hierarchical Sequence Modeling | `2507.07955v2.pdf`, `_highlighted` | arXiv + OpenAlex |
| Tracing the Thought of a Grandmaster-level Chess-Playing Transformer | `2604.10158v1.pdf` | arXiv + OpenAlex |
| Multi-View Risk Classification for Customer Due Diligence | `kdf2020_paper_19.pdf`, `_highlighted` | local only (not indexed by the online sources) |
| Searching for the Right Sample Size | `amaratunga1999.pdf` | DOI + Crossref + OpenAlex |

The two highlighted copies have identical text for fingerprinting; the
`kdf..._highlighted.pdf` copy has no embedded title/author metadata, so metadata
is merged from the plain copy. Both duplicate pairs were detected correctly.

Rejected files were the books (PySpark, Big Data Analytics, Learning Go,
Effective Haskell, Chess, Grokaem security, Modern Tiger), the Compose guide,
lecture plan, exam problem set, handwritten notes, boarding pass, cinema ticket,
VKR act, the ESP32 datasheet, and an organizational-meeting PowerPoint deck.
The ESP32 datasheet is rejected for technical-documentation signals; the slide
deck for presentation signals. The closest call was the LaTeX exam problem set
(`Типовые_задачи...`), rejected for having no abstract/references plus a
problem-set signal. Its full reason list is visible in the discovery report:

```
+latex_source +title_author_block +paper_length
-no_scholarly_signals -problem_set_or_lecture_notes
```

The complete per-file report can be exported from **Settings → Discovery report**
(the share icon writes a JSON file with decisions, reasons, extracted metadata
and logs). It can also be pulled over ADB:

```bash
adb shell run-as io.github.raccoon00.papyrus ls files/reports
adb shell run-as io.github.raccoon00.papyrus cat files/reports/<name>.json > report.json
```

## How discovery works

1. **Scan** walks the configured folders and skips unchanged files using
   path + size + modification time.
2. **Analysis** (MuPDF) reads metadata, page geometry, first-page text and
   last-page text. If the first page has no text layer, page 1 is rendered and
   OCRed with Tesseract.
3. **Classification** scores scholarly signals (arXiv/DOI, abstract, index
   terms, standalone reference headings or numbered citation blocks, LaTeX
   producer, title/author block, paper-length) and penalizes book/form/guide,
   technical-documentation and slide-deck signals. Decisions and reason codes
   are persisted.
4. **Fingerprinting** hashes normalized text from the first pages plus page
   count. Matching fingerprints become copies of one paper.
5. **Enrichment** runs in WorkManager only for newly added papers. arXiv,
   Crossref and OpenAlex responses are merged and cached; failures retry with
   backoff. No metadata request is repeated just because the browser opens.
6. **References** are extracted locally from the preferred copy: the reader
   finds the reference heading, splits numbered or author-year entries, and
   stores normalized line rectangles for tappable overlays. Reference extraction
   also happens lazily when opening an existing paper that has no cached
   references.
7. **Manual override**: rejected/uncertain files remain in the discovery report
   and can be added with **Add anyway**. This is logged as `forced_by_user`
   with the original score and reasons.

Folder names are never used by the classifier. Filenames are only a weak
fallback signal (for example an arXiv ID in a filename).

## Project layout

```
app/src/main/java/io/github/raccoon00/papyrus/
  core/       room database, settings, DI, utilities
  data/       repositories, thumbnails, discovery logging, report export
  discovery/  scanner, PDF analysis, classifier, title/keyword parsing
  metadata/   arXiv/Crossref/OpenAlex clients, WorkManager enrichment
  library/    library, settings and discovery-report UI/viewmodels
  viewer/     MuPDF reader and saved view state
  browser/    in-app WebView browser tab
  tabs/       tab strip and web-tab model
  ui/         root scaffold and theme
```

## Known limitations / next milestone

- Text selection is single-page and does not auto-scroll while dragging past
  the viewport. Highlight removal has no undo yet, and scanned PDFs without a
  text layer cannot be selected until OCR produces one.
- PDFs opened from other apps are copied into Papyrus storage; the original
  file is not edited. Duplicate copies may accumulate if the same external file
  is opened repeatedly.
- Automatic move/rename into a managed paper directory and zip/share.
- Online metadata matching is intentionally conservative; papers not indexed by
  Crossref/OpenAlex stay local-only. Identifier-backed titles (DOI/arXiv) are
  trusted over a weak local title, which fixes download-cover pages that show
  the journal name instead of the article title.
- Reference parsing supports numbered styles and common author-year styles; a
  very unusual citation layout may produce imprecise entry boundaries. Local
  matching is exact DOI/arXiv first, then a high-confidence title match; the
  UI labels title-only matches as "Possible local match". Author-year citation
  matching is heuristic and uses first-author surname plus year.
- Online reference downloads are limited to open-access sources (arXiv,
  OpenAlex, Unpaywall). No paywall bypass or Sci-Hub flow is included.
- Figure previews use the first significant raster or vector figure; some
  unusual layouts may fall back to the first page. Existing thumbnails refresh
  once after upgrade.
- Reference cache version 7 is wiped once on upgrade (alongside the database
  migration adding pinned tabs) so cached references are re-extracted with
  ACL-style author-year entries, same-baseline line fragments, page-spanning
  entries, and trailing-text citations.
- Browser tabs and their history are kept for the current process only; they are
  not restored after a full app restart. WebView downloads and PDF links opened
  inside a browser tab are not handled yet; use the open-in-system-browser
  fallback for those.
- All-files access is required; a SAF-folder mode could be added later.
- The debug APK includes both x86_64 and arm64 native libraries and is ~110 MB;
  release packaging should use per-ABI APKs or an app bundle.

## Licenses

- Papyrus: **AGPL-3.0**.
- MuPDF 1.28.5: **AGPL-3.0** (see [LICENSE](LICENSE) and
  `app/libs/fitz-1.28.5.aar`). The AAR was built from the official MuPDF 1.28.5
  source with the Android NDK for `arm64-v8a` and `x86_64`.
- Tesseract4Android: Apache-2.0; Tesseract/Leptonica licenses apply.
- `eng.traineddata` from tessdata_fast.
