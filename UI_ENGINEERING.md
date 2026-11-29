# UI and feed refresh engineering

## Feed freshness

The old memory page considered itself loaded forever while its object remained alive. Re-fetching the
same fixed country query also often returned an identical first page. Home now checks successful
fetch age on resume and once a minute while resumed at the top; a five-minute-old page revalidates.
Returning quickly from Settings retains the feed. Reading further down the feed does not trigger
background replacement. Explicit **Refresh feed** always requests new data and reports when providers
actually return the same items, rather than falsely promising new videos.

Public Explore rotates through all selected interests (or a small general discovery pool), adds a
rolling 30-day YouTube search date term and broadens the candidate pool with one continuation on
subsequent refreshes. Commons/PeerTube receive the current topic. Search queries are never rewritten.
This is not an official regional chart or a guarantee that every upstream response contains new items.
Signed-in, non-incognito users start on their YouTube recommendation tab; Explore remains available.

## Design and behavior

- Shared spacing, 48dp touch dimensions, sheet headings and sheet shape; custom accent foregrounds
  choose black/white by measured luminance contrast instead of always using white.
- Home keeps Search beside Update; Downloads/library/preferences move to Home options. Region/source
  explanations are on demand. Continue watching can be hidden without erasing local history.
- Search keeps source chips, with advanced type/date/duration/live filters in a resettable sheet.
  Keyboard-open layouts hide bottom chrome and apply IME padding. Incognito doesn't display stored
  search history or request background autocomplete suggestions.
- Guest library copy emphasizes local saved content rather than requiring account access.
- Player sheets share headings; seekbar has a 48dp hit area and accessibility set-progress semantics.
  Mini-player adapts controls/thumbnail size for narrow/large-font windows and confirms close/swipe-stop.
- Root chrome collects only current-video presence and active-download count, not all progress updates.
  Video cards collect only their own saved playback position. Visible state is lifecycle-aware.
  Root backdrop capture is disabled when no floating chrome needs it; blur radius is bounded.
  System-disabled animations use static loading placeholders and opaque app chrome.
- File import/export is bounded (8 MiB imports), interruptible background I/O, with progress/cancel,
  error messages, and explicit confirmation before replacing the local library. Existing Settings
  search highlighting and grouped categories are preserved instead of duplicating those controls.
- Available-width/font-scale navigation adaptation and compact cards improve small/multi-window/
  large-font layouts. This is not certification of every fold hinge/posture or physical phone.

## YouTube history

The user's consent is honored through the existing signed-in account session and Watch history sync
setting (already on by default). Guest and incognito sessions never report. A report is delayed until
15 seconds of actual continuous playback; seeking/buffering restarts that interval. Only the actual
media interval is reported, not a fabricated full-video watch. Tracking endpoints must be HTTPS on
an explicit YouTube host allowlist before account headers can be attached. Successful reports
invalidate account recommendation/history memory caches; failures remain visible in Account check.
This is best-effort authenticated compatibility behavior, not a guarantee of immediate algorithm
changes, an official public watch-history API, or an account/login restriction bypass.

## Release gate and visual review

The mandatory emulator gate includes changing-provider-result refresh, honest unchanged refresh,
search filter reset, existing guest discovery/save/playback and Room/privacy/signed-upgrade tests.
`UiVisualContractTest` captures offline fixed-content cases for light/dark/AMOLED+glass, 1.8x font,
compact list, landscape and tablet-sized windows. It asserts usable touch bounds and compares pixels
against reviewed source PNG assets (per-channel tolerance 12; at most 1% changed pixels). Missing
baselines fail rather than auto-accepting a new appearance. Captured candidates/reports are artifacts;
only explicit reviewed assets become regression baselines. The matrix is not a substitute for
manual TalkBack, physical foldable, battery or real-phone visual/performance review.

## Android 11 crash / repeated refresh follow-up

The 15-second watch-history job inherited the app's Default dispatcher and then read
Media3 getters off the main thread. It now explicitly uses Main through suspension.
A 40-second offline fixture waits for the real scheduled history job to complete, so
short guest fixtures can no longer hide this regression. CI also runs the guest/crash
suite on API 30 before the existing API 34 visual/signed-upgrade gate.

Home no longer displays the permanent region/recommendation and provider-status rows:
Refresh feed and Feed status live in Home options, pull-to-refresh remains, and refresh
feedback is transient. Search and Update stay in the toolbar. Public discovery advances
bounded in-memory continuation cursors rather than repeatedly fetching page two; unseen
retrieved candidates precede already displayed ones. Account history success invalidates
both the cache slot and live Paged reference so returning Home actually revalidates.
History sync defaults on but still respects sign-in, the user's sync setting and incognito.
No guest library is uploaded; YouTube may still return unchanged recommendations.

## Account/Shorts/subscriptions and direct navigation follow-up

Home actions are now separate 48dp icons rather than a profile dropdown; Downloads
has its own bottom destination. Device history remains the primary local history even
when an account is present, with a separate YouTube history destination. Measured
continuous playback intervals are stored separately from resume positions; existing
backups migrate with zero measured watch time, never invented full-video watches.

History delivery now uses authenticated WEB tracking only, rejects redirects/unsafe
hosts, surfaces transport errors, and checks the remote history feed before saying
"Confirmed". A successful HTTP acknowledgement alone is labelled sent/unconfirmed.
The playback threshold is three seconds or half a short video's duration (minimum
500ms), with up to three attempts per playback. An explicit Sync recorded history
operation retries up to 50 measured pending records, respecting session/privacy.
Prior resume-only records cannot be reconstructed into honest watch intervals.

Account-feed invalidation emits a revision collected by open Home/account/subscription
screens. Repeated identical recommendation first pages advance actual server pages,
not just a random reorder. Account requests bypass HTTP caches. Dedicated FEshorts
browse has bounded search fallback, continuation support and visible refresh/retry;
unrelated long videos are no longer inserted to disguise an empty Shorts feed.
Subscription groups request their own channels; channel failures are visible, and a
mixed local PeerTube list no longer disables the signed-in YouTube subscription feed.

CI fixtures cover delivery-vs-confirmation, rejection/cancellation, recommendation
page progression, Shorts/fallback/continuations, partial subscription failures, old
history migration, and direct Home/Downloads/Shorts navigation. They do not prove a
real private YouTube account accepted a write: no user session or Google account is
available in CI. The app must show that account-specific result instead of promising
that all upstream/account/network-dependent features always work.

## Android 11 foreground-service deadline / calm Home follow-up

Media3 can enqueue startForegroundService during playing and deliver that start after
pause/stop or an empty timeline. PlaybackService previously relied entirely on a future
Media3 READY notification. It now acknowledges every delivered onStartCommand with a
synchronous ServiceCompat.startForeground **before** session/player lazy construction.
A pre-existing Media3 notification is reused; the bootstrap and the provider share ID
1001/channel playback, so controls/artwork are not replaced by a second notification.
Bound-only idle Home does not promote the service. A bounded startup cleanup removes
an idle bootstrap; ongoing/paused media ownership returns to Media3 without an update
loop. Idle service restarts are non-sticky; this does not autoplay a saved queue.

The mandatory API 30/API 34 gate starts the real foreground service with an empty
player, repeats queued starts during rapid local playback/stop, crosses the real Android
watchdog interval, and checks idle foreground/notification cleanup. These are emulator
regressions, not certification of the Symphony vendor firmware.

The Home utility icon tray is removed. The toolbar contains only brand, Search and
Update; feed-category chips remain navigation. Library/Account/Settings stay under You,
Downloads remains a bottom destination, pull/reselect refresh remains, and TalkBack has
a custom Refresh feed action. Continue watching has an in-section Hide action and a
persisted Content-settings switch. Region/sync explanations live in Settings rather
than an always-visible Home row. Shared card/sheet visual baselines remain unchanged.

## Coordinated collection/player upgrade (user-approved scope)

This update adds workflows, not a second Home toolbar. Existing sleep, gesture,
equalizer, download and playlist features are not counted as new.

- Saved moments: explicitly named local video timestamps, player settings sheet,
  searchable/sortable library destination, rename/remove/share, and JSON backup
  migration with an empty default for old libraries. Incognito hides moments and
  rejects saving at the confirmation boundary. A bookmark is never measured watch
  time or proof of a YouTube history write. Opening a saved moment uses a completed
  local download when available, otherwise the original video link; timestamp
  sharing depends on the destination provider supporting its time parameter.
- Queue: bounded reorder, shuffle only upcoming entries, clear upcoming, deduplicated
  batch append, and save the queue as a local playlist. Changing order must preserve
  the current media item/position and update its queue index.
- Device library: tokenized title/creator search, stable sort, explicit duration
  buckets (unknown/live excluded when a length bucket is chosen), multi-selection,
  select matching/deselect, play/shuffle/queue, playlist from a selection, and
  confirmed local-only removal. Removing local likes/history never silently sends
  unlike/history-deletion requests to the account; the confirmation explains scope.
- Downloads: query/type/status intersections, stable sort, completed-byte summary
  excluding unfinished estimates, retry eligibility guards and matching-active
  cancellation confirmation. Completed files are protected by a fresh status check.
  Retry restarts work; this is NOT HTTP range-resume or pause. Async persistence
  snapshots the latest state under the write mutex, avoiding stale queued saves.
- Playlists: search/filter/sort views, independent duplicate, and persist a chosen
  sort without removing hidden items. Manual reordering is disabled in filtered or
  sorted views to avoid misleading indices. Playlist tools replace a crowded header.
- Shorts: persistent Fit/Fill, accessible playback tap label, per-video retry and
  continuation retry without discarding the current feed. Search has a local-history
  clear confirmation independent of watch/account history.

CollectionUpgradeTest covers pure filters, bucket boundaries, ordering, queue identity,
download eligibility/sizes, and old/new bookmark serialization. The mandatory API 30
and 34 CollectionUpgradeGateTest exercises actual selection/confirmation, bookmark
privacy/backup, timed offline playback/queue changes, protected batch cancellation,
independent playlist duplication and search-history clearing. New screen captures are
review candidates only; existing visual baselines are not autoaccepted. Android 11
foreground watchdog and signed v108 upgrade gates remain mandatory. No private account
or physical OEM firmware is available in CI.

The first new-screen review exposed cramped legacy download rows on 320dp phones.
Download primary/menu actions now sit below the details, with a smaller thumbnail
for narrow/large-font devices; a 140dp minimum details-width assertion protects the
fixture phone. Selection mode uses a full-width, single-toggle checkbox row rather
than nesting a thumbnail, video playback menu and checkbox into the same narrow row.

## Orvixa identity + study update (approved before implementation)

Orvixa replaces the default Vidora display identity. `AppBrand.displayName` maps only
an absent/empty/old default to Orvixa; custom display names remain unchanged. Package
id `com.vidora.app`, signer, all 24 legacy launcher alias ids, settings keys, data files,
existing download folders and the v108 signed-upgrade baseline stay stable. The icon
generator now emits an original orbit/play ribbon (dark ink/mint default), including
monochrome variants. Home uses the matching original mark instead of the red play badge.
Public app/widget/welcome/update labels and new release APK filenames use Orvixa.
Historical source/type names and copyright notices are deliberately retained. The
fixed-word component golden fixtures remain historical sample content; no golden is
silently changed to approve the new brand. Actual Home/feature captures are reviewed.

A–B repeat uses explicit marks at least 1 second apart, actual Main-thread player
seeks, no polling while paused/buffering, and clears on a different video, stop,
whole-video loop or seeking outside the range. Whole-video loop and A–B repeat are
mutually exclusive; choosing sleep-at-end clears the section so the video can end.
Rewinds remain seeks, never fabricated watch-history intervals. It is not sample-
accurate audio editing; normal ExoPlayer/stream seek granularity still applies.

Saved moments gain bounded 4000-character plain-text study notes. Note search includes
label/video/creator/note tokens; sharing includes a note only by an explicit share
action. Incognito still hides moments and blocks note writes at confirmation. New
JSON note/pin fields default safely for old backups. Pinning a playlist adds it to
Quick access under You, never a new Home action row. Duplicate playlists start unpinned.

Sleep timers add validated 1–240 minute custom durations and 5/15 minute extensions,
using an elapsed-realtime deadline for countdown/extension rather than wall-clock
changes. Local playback retains a running timer instead of hiding a still-running
job. Completed download cancellation is guarded again inside the atomic state update.

Pure tests cover branding normalization, legacy alias catalog identity, A–B bounds,
custom duration limits, note token search and old/new backup serialization. API 30/34
feature gates additionally inspect real manifest aliases/labels, edit/search/backup
notes, pin/restore/discover Quick access, validate/extend timers, and listen for actual
offline A–B rewind seeks before checking section reset. The original foreground
watchdog, collection, shared visual and signed-upgrade gates remain mandatory.

## Discovery / transcript upgrade

Search has explicit local saved presets (query, provider, type, duration, date,
hide-live) separate from automatic history. Saved presets are capped at 50 and
hidden/blocked in incognito, including confirmation-time checks. Clearing search
history leaves presets intact. Unknown future enum values fall back safely.

Player settings → Search transcript loads only a selected existing caption track.
WebVTT/SRT text is parsed into bounded plain-text timed cues; metadata and invalid
intervals are ignored. Filtering never invents captions. Tapping a cue seeks the
current video only. Empty/error/retry/language states are explicit. Requests use
HTTPS without cookies/account headers/cache/redirects, reject private resolved
addresses, cancel on sheet/track changes and read at most 1 MiB / 8,000 cues.
Auto-generated tracks are labelled. Providers without captions or compatible timed
text cannot produce a transcript; this is not speech recognition.

Playback-speed memory is opt-in per video (at most 200), includes subsequent speed
changes while opted in, applies on remote and local playback, and returns to the
default when leaving a remembered video for an unremembered one. Unremembered
session speeds otherwise keep their existing behavior. Incognito ignores saved
speeds and blocks writes; entering it resets the current speed to the default.

You → Playlists and individual playlists expose portable JSON files. The v1
`orvixa-playlist` format carries ordered public video metadata, not history,
account credentials, pins or private library ids. User-selected document IO runs
off-main, capped at 1 MiB and 1,000 videos. Strict validation and duplicate URL
removal precede a name/count/title/link preview. Cancel mutates nothing; explicit
Create playlist appends an independent playlist and never restores/replaces the
library or downloads content. Whole-library backups remain separate and compatible.

`DiscoveryStudyUpgradeTest` covers parsers, bounds, unsafe inputs, old/new backup
compatibility, fallback enums, cancellation, and scoped/private speed selection.
`CollectionUpgradeGateTest` adds real Compose saved-preset restoration, import
preview/cancel/confirm, explicit speed toggle and actual offline timestamp seeks.
These deterministic offline gates do not certify live provider caption availability,
private YouTube account behavior or physical Symphony OEM background behavior.

## Offline / personal library and Music upgrade

The bottom bar stays at five destinations: Home, Shorts, Music, Downloads, You.
Subscriptions remain functional via You (pill and grouped row), not a sixth cramped
phone tab or extra Home action. Music uses the existing YouTube `music_songs`
extractor filter, exact submitted query, shared paged loading/retry and real player
queues. Song opens prefer actual audio streams; normal video opens leave Music's
audio-first mode. Global block/watched filters also apply to Play songs. Offline
audio opens Downloads with its Audio filter preselected. No official affiliation,
Premium access, rights bypass or private Music-library certification is claimed.

You → Personal tools adds read-only SAF device media, rule-based smart playlists,
measured playback totals and storage review. File/folder grants are user selected;
no broad media/storage read permission or background scan is added. Folder scans
are interruptible, bounded (depth 12, 500 folders, 10,000 visited documents, 1,000
media files) and commit only after a successful full scan. Index cap is 2,000 files
and 20 roots. Rescan is explicit; forget removes only index entries, not files.
Restored local URIs may require reselection on another device. Device playback uses
DefaultDataSource content URIs, queue navigation, private-safe resume positions,
existing MediaSession/background controls and explicit missing-permission errors.

External captions are bounded UTF-8 SRT/VTT parsed with the existing caption parser,
kept in memory only for the current video, rendered in a high-contrast overlay in
normal/fullscreen/PiP surfaces. Native captions are hidden while that overlay is
active. Offset is ±60 s in 500 ms steps, positive = later. Source text/timing resets
on video change. No caption file is executed or uploaded.

Smart rules operate dynamically over liked/Watch later/local-playlist/completed-
download metadata. Creator contains, minimum duration, not-in-device-history and
downloaded-only predicates do not copy/mutate source collections or download files.
Rules are local (50 cap), hidden in incognito; completed downloads play locally,
including subsequent queue items where an offline record is available.

ListeningClock uses monotonic elapsed playback sampling, never seek position,
video duration or speed multiplication. Pauses/buffering, >2 s process gaps,
incognito and disabled device history/recording are excluded. Daily video/audio
totals flush at 10 s or pause/stop, retain 90 days, and are clearable independently
of history. No old history is reinterpreted as measured playback. Sub-second sample
loss on transitions/crash is preferable to invented watch time.

Storage manager queries completed download sizes (up to 500 per view), previews
selection and requires confirmation. Active/playing/shared-with-unselected URI
files are protected; refused deletion keeps the record and reports partial results.
It never deletes arbitrary user-selected device folders. Playback-cache cleanup
uses MediaCache's API after explicit stop confirmation, never recursive cacheDir
removal; image/update/login/library data are outside its scope.

PersonalLibraryUpgradeTest adds pure rule/timing/clock/date/backup tests. API30/34
CollectionUpgradeGateTest covers music-filter dispatch + real PCM audio decoding,
local content-URI playback/resume, external offset controls, measured time/privacy,
dynamic rules, and storage preview/cancel/delete preservation. Guest navigation
checks both Music and Downloads bottom targets. music-tone.wav is a small generated
CC0 fixture, not third-party music. These offline tests cannot establish live
upstream availability, paid rights, authenticated private behavior or physical
Symphony background reliability. Existing signed-upgrade/visual/foreground gates
remain unchanged and mandatory.
