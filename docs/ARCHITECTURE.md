# ThumbStitch Architectural Design Document

**Status:** Draft / Proposed
**Target:** Android 8.0+ (API 26+)
**Primary stack:** Kotlin, Jetpack Compose, AndroidX Ink
**Repository role:** Initial architecture and issue-planning document

## 1. Purpose

ThumbStitch is an Android cross-stitch game in which the player makes stitches by physically drawing each diagonal leg of an X with a finger or stylus. Existing cross-stitch games commonly reduce stitching to tapping or coloring a grid cell. This project treats the gesture itself as the core mechanic.

The first product question is deliberately narrow: **does drawing `/` and `\` across a fabric cell with a thumb feel enough like stitching to be satisfying?**

The architecture therefore optimizes the first release for interaction quality, deterministic game rules, offline operation, and easy iteration rather than accounts, commerce, large pattern catalogs, or social features.

## 2. Goals

### 2.1 MVP goals

1. Display a cross-stitch pattern on a square fabric grid.
2. Allow one-finger or stylus input to draw a diagonal stitch.
3. Recognize a valid `/` or `\` gesture within a single grid cell.
4. Snap an accepted gesture to a clean rendered thread segment.
5. Combine two opposite diagonal legs into a completed `X` stitch.
6. Reject or gracefully undo invalid gestures.
7. Support thread-color selection.
8. Support two-finger pan and pinch-to-zoom without accidentally stitching.
9. Save progress locally and restore it after app restart.
10. Provide subtle haptic feedback for accepted and rejected actions.
11. Ship with at least one small built-in test pattern, initially a roughly 20x20 heart.

### 2.2 Non-goals for MVP

- User accounts or cloud synchronization
- Multiplayer/social features
- Advertising or in-app purchases
- Photo-to-pattern conversion
- Pattern marketplace/catalog service
- DMC catalog completeness or inventory management
- Backstitch, French knots, quarter stitches, or specialty stitches
- Cross-platform support
- Network dependency
- Sophisticated game progression or achievements

These are possible later features but must not complicate validation of the stitching interaction.

## 3. User experience principles

### 3.1 The stitch is the game

The player should not merely tap a cell. A normal full cross stitch requires two deliberate diagonal gestures.

Example sequence:

1. Touch near the top-left corner of a cell.
2. Drag toward the bottom-right corner.
3. Release near that corner.
4. The app accepts and snaps the gesture to a clean `\` thread segment.
5. Touch near the bottom-left corner.
6. Drag toward the top-right corner.
7. The app accepts and renders `/` over the first leg.
8. The cell is a geometric X; it counts as complete and produces a subtle
   haptic tick only when its thread color matches the pattern target.

The opposite drawing direction for either diagonal should also be valid.
A geometric X and a completed cell are distinct: a wrong-color X and a stitch
on an empty target are not completed cells. Completion currently requires the
two target-color diagonals; pattern-defined non-X stitches are tracked in #97.

### 3.2 Forgiving, not sloppy

The user is drawing with a thumb, which obscures the target. Recognition should be tolerant while preserving intentionality.

Initial tunable values:

- Start/end corner tolerance: ~30% of cell width
- Required diagonal traversal: >=70% of corner-to-corner distance
- Dominant movement direction must match one of the two diagonals
- A stroke may begin/end slightly outside the cell
- Gesture parameters must be constants/configuration, not scattered magic numbers

These thresholds are hypotheses to be tested on real phones.

### 3.3 Gesture ownership

- One pointer: stitch input
- Two or more pointers: viewport navigation
- Pinch: zoom
- Two-finger drag: pan

Once a second pointer appears, the active stitch candidate should be cancelled rather than accidentally committed.

## 4. Technology choices

### 4.1 Android application

Use **Kotlin + Jetpack Compose** rather than a game engine for the initial implementation.

Reasons:

- The application is primarily a 2D touch/drawing UI rather than a physics/simulation game.
- Compose provides the surrounding application UI and state model.
- Native Android input and haptics are directly available.
- It keeps the project conventional for Android tooling and GitHub Copilot-assisted development.

The application UI uses Material 3 Expressive through `ThumbStitchTheme`, with
the bundled Dongle typography and Material's expressive color and motion
defaults. Material components inherit that theme; the custom board, pattern
colors, stitching rules, and saved progress remain independent of it.

### 4.2 Ink input/rendering

Use **AndroidX Ink (`androidx.ink`)** for low-latency in-progress stroke capture/rendering where it materially improves the feel of the finger-following thread preview.

Architectural rule: game rules must not depend directly on AndroidX Ink types. Input samples are converted at a boundary into application-domain coordinates/events. This keeps gesture recognition independently testable and permits replacing the rendering/input implementation if necessary.

### 4.3 Minimum Android version

Initial `minSdk`: **26 (Android 8.0)**, matching the current requirements of the Android Ink API considered for the project.

## 5. High-level architecture

Use a pragmatic layered architecture rather than a highly abstract framework.

```text
UI / Compose
  |-- PatternScreen
  |-- Palette
  |-- HUD / controls
  |-- Navigation gestures
  |
  v
Interaction Controller
  |-- pointer ownership
  |-- screen -> board coordinate transform
  |-- live stroke preview
  |
  v
LiveStrokeController / BoardTransform
  |-- snaps the live endpoint
  |-- constructs a normalized StrokeCandidate
  `-- invokes the recognizer
  |
  v
StitchValidationPolicy (domain)
  |-- StitchAcceptancePolicy: STRICT_ASSIST or FREEFORM
  |-- geometryConfig() -> StitchRecognizerConfig
  `-- isColorAccepted(selectedColor, targetColor)
  |
  v
StitchRecognizer (domain)
  |-- normalized points and policy config
  |-- corner traversal and multi-cell rules
  `-- StrokeRecognitionResult: Accepted / Rejected / Cancelled
  |
  v
PatternScreen gameplay handling
  |-- apply the color policy to an Accepted result
  |-- STRICT_ASSIST rejects a wrong or missing color
  `-- FREEFORM accepts palette colors regardless of target color
  |
  v
Game Domain
  |-- Pattern
  |-- PatternColor
  |-- StitchConnection
  |-- PatternProgress / StitchCellProgress
  `-- StitchValidationPolicy
  |
  +----------> Rendering
  |             |-- fabric/grid
  |             |-- committed thread
  |             `-- transient stroke
  |
  `----------> Persistence
                |-- pattern assets
                `-- saved progress
```

### 5.1 Dependency rule

The domain layer must contain no Android UI classes. Recognition should operate on normalized/domain points rather than `MotionEvent`, `Canvas`, or Compose-specific objects.

This is important because gesture classification should have dense unit tests without an emulator.

## 6. Domain model

`Pattern` contains the palette and run-encoded target cells; it is separate from
`PatternProgress`, which identifies the pattern and revision and stores only
cells with visible thread. A cell position uses zero-based row and column
coordinates. Empty progress is represented by the absence of a cell entry.

A pattern of W x H stitch cells has (W + 1) x (H + 1) fabric intersections
(holes). Each cell uses its four surrounding intersections. Adjacent cells
share the holes along their border, but visible thread connections belong to
individual cells: a right edge in one cell does not add a left edge to its
neighbor.

Each stitched cell has one palette color and any nonempty combination of six
semantic connections between its corners: the two diagonals, top, bottom,
left, and right. Thus empty, either diagonal, an X, either horizontal edge,
both horizontal edges, either vertical edge, both vertical edges, and other
combinations can be represented. Representation is not a judgment of whether
a cell is correct or whether a gesture is allowed; those are separate policies.
Do not store raw freehand geometry as authoritative stitch state.

Freeform also stores a long stitch as one colored connection between two
distinct board holes whose row or column differs by more than one. Its endpoints
are unordered; repeating it in reverse with the same color does not add another
stitch. Long stitches do not contribute to cell completion. They remain
independent of cell-owned stitches and can overlap them.

In physical cross-stitch, the needle passes through shared holes and travels
along the back of the fabric between visible diagonal legs. This informs the
geometry, but the prototype models only visible front-side thread, not the
hidden thread on the back.

## 7. Coordinate systems

Explicitly separate coordinate spaces:

1. **Screen coordinates**: physical touch/display pixels.
2. **Board coordinates**: continuous coordinates after inverse pan/zoom transform.
3. **Cell-local coordinates**: normalized `0.0..1.0` space inside one cell.

The recognizer should primarily consume cell-local coordinates. A 12 mm physical cell and a heavily zoomed cell should therefore behave equivalently.

A dedicated transform component should own conversions. Do not duplicate transformation math in gesture recognition and rendering.

`BoardTransform` uses the fitted rendering layout, with board coordinates measured
in cell widths from the top-left corner. Zoom scales the fitted cell size around
that origin; pan is a screen-pixel offset applied afterward. Cell lookup uses
half-open bounds: shared edges belong to the cell to the right or below, and the
outer right and bottom edges are outside the board. Once a cell is selected,
local conversion also allows points outside `0.0..1.0` to follow a stroke that
leaves the cell. A zero-sized layout cannot produce an invertible transform.

## 8. Stitch recognition

### 8.1 Input

A candidate stroke contains:

- pointer ID
- ordered input points
- timestamps
- board/cell coordinates
- target cell determined from the gesture

Pressure may be captured when available, but it must not affect MVP correctness because normal finger input cannot be assumed to provide useful pressure information.

### 8.2 Recognition algorithm

The current recognizer is geometric. Pointer down selects a nearby hole and
starts a finger-following preview; pointer up selects the ending hole. Movement
between them does not create intermediate stitches. A second pointer cancels the
candidate for navigation. Endpoints must meet the configured corner tolerance and
minimum traversal, and a same-hole gesture is rejected.

Single-cell endpoints are classified into the two diagonals or four edges and
filtered by the configured allowed connections. Freeform accepts a long stitch
between any two valid holes outside a single cell, regardless of those cell
connection filters. It produces one straight thread, not a series of stitches.
Strict Assist currently accepts only single-cell diagonals because the current
pattern describes full X stitches. Future pattern-defined stitches may include
other shapes and lengths; Strict Assist should then follow the pattern.

### 8.3 Recognition result

```kotlin
sealed interface StrokeRecognitionResult {
    data class Accepted(
        val position: CellPosition,
        val connection: StitchConnection
    ) : StrokeRecognitionResult

    data class AcceptedLong(
        val start: GridIntersection,
        val end: GridIntersection
    ) : StrokeRecognitionResult

    data class Rejected(val reason: RejectReason) : StrokeRecognitionResult

    data object Cancelled : StrokeRecognitionResult
}
```

The recognizer reports geometry only: a cell `connection` can be a diagonal or
an edge; a long result contains its two board holes. It does not choose a thread color, compare against
the pattern target, or decide whether a repeated or wrong-color leg is legal.
Those are game-policy decisions over `Pattern` and `PatternProgress`, kept
outside recognition so the geometric unit tests remain independent of UI and
gameplay policy.

Possible geometric rejection reasons should be explicit and testable:
`NOT_OPPOSITE_CORNERS`, `TOO_SHORT`, `TOO_FAR_FROM_CORNER`, and
`CROSSES_MULTIPLE_CELLS`. Wrong-color rejection belongs to the separately
configurable gameplay policy, not the recognizer.

### 8.4 Questions to test with Amanda

- Should a wrong-color stitch be rejected, accepted as a mistake, or allowed with an optional assist mode?
- Should the player always draw the traditional lower leg before the upper leg, or should either order be accepted?
- Should repeating an existing diagonal do nothing, replace it, or count as an error?
- How much corner tolerance feels natural under a thumb?
- Should the live thread exactly follow the finger or magnetically move toward its target corner?

These should remain policy/configuration choices rather than assumptions embedded in the recognizer.

## 9. Rendering

Render three conceptual layers:

1. **Fabric layer**: background, grid/fabric texture, pattern symbols or hints.
2. **Committed-stitch layer**: canonical thread geometry for accepted stitches.
3. **Transient-ink layer**: low-latency finger-following preview for the current stroke.

Committed stitches should be rendered from the semantic game state, not from freehand input samples.

The pattern screen initially fits the whole board in its available space. It draws
run-encoded target color hints on the fabric, grid intersections as holes, and
the connections in sparse progress using each stitched cell's own color.
Cell-owned connections are drawn in row-major cell order and connection enum
order, including coincident edges; drawing does not change or assess progress.
Long stitches are then drawn as single straight segments between their holes.
The built-in small cow starts with empty in-memory progress. The thread drawer
lists only colors used by the loaded pattern, including fabric when empty cells
occur. Fabric is not stitchable; a selected thread must match the target color.
The thread drawer uses labeled swatches that can later be replaced with spool
artwork. Saving is later work.

In split-screen gameplay, the read-only reference replaces target-color fills
with a deterministic emoji key, independently of the freeform guide opacity
setting. Each used color has a distinct key, shared with the thread picker;
when the emoji pool is exhausted, numeric suffixes distinguish additional colors.
Empty cells remain fabric. The reference positions its symbols using the board
viewport transform and continues to show committed stitches. Its two-finger pan
and pinch-to-zoom are independent of the interactive canvas and never edit
progress or thread selection. Drag the divider or use the preview-height slider
in Quick Settings to resize the two areas; the preview occupies 30% to 70% of
the space available to the boards (excluding the divider). The setting is held
in screen state, not saved between sessions. The
interactive canvas hides target colors completely while retaining the fabric,
grid, holes, committed stitches, and live stroke preview. Guide opacity cannot
be adjusted in split-screen mode; switching back to freeform restores the
previously selected guide opacity.

The gameplay gear opens a reusable Quick settings bottom sheet. It exposes
haptics, sound, grid visibility, and (in freeform mode) guide opacity, plus an All settings
action for less-frequent preferences. Quick settings are held by the screen
as UI state and passed into the board renderer; haptics and sound remain
available settings until their runtime effects are implemented.
The split-screen emoji-key mode is labeled “Gameplay” and appears before
“Freeform” in its mode chooser. Quick Settings uses a centered purple 42 sp
title, 36 sp bold section headings, and 34 sp control labels. Radio and
switch rows retain 48 dp minimum targets, with 16 dp spacing after radio
buttons; slider-row padding is kept compact.
The drawer's Advanced settings level contains remover traversal and angle
tolerance controls plus the allowed stitch connection choices.
When completed-cell protection is enabled, it protects the two diagonal
connections forming a completed `X`; extra freeform edge connections in that
cell remain removable. Disabling protection allows removal of the diagonals too.
The remover still uses an unanchored swipe; a crossed long stitch is removed
as a whole, including when a swipe removes multiple stitches. Completed-cell
protection applies to the cell's diagonal connections, not to long stitches.

The launch screen is a pattern hub. App text uses the bundled Dongle font so
the typography is available offline; Material typography is 6 sp larger than
its default sizes. The single-line ThumbStitch wordmark uses measured text
autosizing up to 88 sp to fit beside the 64 dp app icon; “Thumb” renders in
black and “Stitch” in the brand purple `#6846A1`, matching the checked-in gear
icon. The launcher uses an adaptive icon cropped from the approved app artwork
so its purple fabric and crossed threads fill the launcher mask. The icon and
wordmark share a centered row, with “A calmer, brighter place to stitch.”
centered below in gray at 40 sp.
“Pick a pattern, make it yours.” is centered above the pattern chooser and
save/load actions.

The hub offers Continue and a built-in pattern chooser. Choosing a pattern
shows its projects and a new-project action; creating a project requires a
name and lets the user choose gameplay mode and acceptance policy. Other rules
initially use the current Quick Settings. Existing projects for the same
pattern stay independent. The main menu saves a dated checkpoint with an
optional name for the selected project, lists its checkpoints, and confirms
before restoring. Autosave updates the working project rather than creating
dated snapshots. Restoration first creates a separate recovery checkpoint.
Manual checkpoint creation from inside the editor remains unimplemented.
Starting a new
project keeps existing projects. The chooser also offers a confirmed,
permanent deletion of a project and all its checkpoints. Import and export are
deferred.

Regression tests cover opening an existing project directly from the chooser,
restoring a named checkpoint without losing its source, and recovering the
pre-restore stitches. Focused hub tests cover the empty checkpoint list and
verify that failed saves and restores show an error and can be retried.

For MVP, visual thread can be a high-quality stylized line. More realistic floss can follow later using custom brushes/textures once interaction has been validated.

## 10. Viewport behavior

Maintain viewport state independently of game state:

```kotlin
data class BoardViewport(
    val zoom: Float,
    val panX: Float,
    val panY: Float
)
```

Current constraints:

- Minimum zoom: full pattern fits with a 48 dp empty viewport border (reduced
  for very small viewports)
- Maximum zoom: 8x fit scale
- Pan allows every board edge to be moved at least the border distance from the
  viewport edge; a board that fits within the bordered area is centered on that axis.
  The border is outside the pattern and contains no cells
- Transition from one-finger stitching to multi-touch navigation cancels the stitch candidate
- Navigation owns the gesture until all fingers lift; rotation is not applied
- Pinch zoom is centered on the fingers, subject to the zoom and pan bounds

## 11. Haptics and feedback

Feedback should communicate state without becoming annoying.

Proposed MVP signals:

- accepted half-stitch: light tick
- completed X: slightly stronger tick
- rejected gesture/wrong color: short distinct bump
- visual rejection: transient fade/red highlight, not an intrusive dialog

Haptics should be user-disableable and centralized behind an interface so unit/domain code does not depend on Android vibration APIs.

## 12. Persistence

MVP should be offline-first.

Persist:

- pattern ID/version
- cell stitch states and colors
- selected color
- optional viewport state
- last-played timestamp

A simple local persistence implementation is sufficient initially. Prefer a repository interface so the first implementation can use DataStore or a small serialized representation without committing the domain model to a storage mechanism. Room is unnecessary until data relationships/querying justify it.

The local persistence contract distinguishes:

- **pattern identity**: stable `patternId` plus positive `patternRevision`;
- **save schema identity**: `schemaVersion`, independent of pattern identity;
- **working project identity**: nullable `projectId` and project display metadata;
- **checkpoint identity**: nullable `checkpointId` scoped to a project;
- **semantic stitch state**: sparse cells and long stitches; and
- **resume state**: nullable `selectedColorId`, `acceptancePolicy`, and
  `gameplayMode`.
- **complete project settings**: tolerance, traversal, snapping, allowed
  connections, remover behavior, haptics, sound, guide opacity, grid visibility,
  split-screen height, gameplay mode, acceptance policy, and autosave milestone;
- **durability evidence**: monotonic `saveSequence`, pending-write evidence,
  checkpoint kind, and explicit success/failure state; and
- **checkpoint class**: the codec recognizes manual, autosave-milestone, and
  recovery. Autosave updates the working file; it does not create dated
  autosave-milestone checkpoints.

Legacy saves are project-identity unknown. The app must preserve that absence:
it must not invent a project name, checkpoint name, timestamp, acceptance policy,
or gameplay mode. Legacy v1/v2 metadata is represented as `unknown`, not as a
default or inferred value.

Schema version 1 is the original sparse-cell format and has no long stitches.
Schema version 2 adds `longStitches`. Both remain readable. Schema version 3 is
the stable project-save contract and is written for new and migrated saves. It
contains all v2 fields plus required, nullable project metadata fields:
`projectId`, `checkpointId`, `displayName`, `createdAtMillis`,
`updatedAtMillis`, `acceptancePolicy`, `gameplayMode`, `settings`,
`saveSequence`, `checkpointKind`, and `recoveryWarning`. Nullable means unknown
or not applicable; it does not mean a value should be guessed. Unknown future
schema versions, missing required v3 fields, malformed JSON, duplicate fields,
trailing content, invalid cells or stitches, unavailable patterns, and
mismatched pattern ID/revision are explicit errors.

Each sparse cell has zero-based `row` and `column`, `colorId`, and a nonempty
`connections` array using `BACKSLASH`, `SLASH`, `TOP`, `BOTTOM`, `LEFT`, or
`RIGHT`. A long stitch has `startRow`, `startColumn`, `endRow`, `endColumn`, and
`colorId`. Cells and long stitches use pattern coordinates and remain independent
of the viewport. Viewport, transient strokes, and last-played time are not saved.

Migrations are compatibility transforms only. v1 is migrated by adding an empty
long-stitch set; v2 is migrated by retaining all semantic state. There is no
automatic remapping of geometry across pattern revisions. Older pattern revisions
remain addressable by their own save files. If a requested pattern revision is
unavailable or a save does not match the loaded revision, the repository reports
an explicit incompatibility and does not load an empty project or substitute a
different revision.

Before a v1/v2 save is converted in place, the repository preserves its original
bytes in a versioned `.legacy-v1` or `.legacy-v2` file and uses an atomic write
for the v3 replacement. A failed migration leaves the original save and legacy
copy intact and can be retried. Normal saves reject unsupported, corrupt, or
otherwise unvalidated existing files. After an explicit user confirmation, the
repository can replace the confirmed save only after preserving copies of its
original base, backup, and interrupted-write files. Confirmation is bound to
the exact bytes observed and must be requested again if those files change.
Failed preservation aborts the replacement. These copies are app-private, not
device-loss backups. The confirmation UI is not yet implemented.

Working projects and checkpoints use independently addressable app-private files.
The repository can enumerate projects and checkpoints, create a project or
checkpoint, load/save a working project, and restore a checkpoint. Restoring
first checkpoints the supplied in-memory working state, if present, or the
persisted state otherwise. If the in-memory and persisted content differ, it
preserves both as recovery checkpoints before replacing the working file. It
does not modify the source checkpoint. A restore failure can leave recovery
checkpoints and may have reached disk; the user is told to check recovery
points. The editor must successfully save before returning to the main menu.
App-private project/checkpoint files are not backups against uninstall or device
loss; export/import remains separate.

Project deletion validates the selected working file before deleting its
recognized working, checkpoint, backup, interrupted-write, and preserved-copy
files. An unrecognized related file prevents deletion. Checkpoints and ancillary
files are deleted before the working file; a failure is reported and may leave
a partially deleted project for retry. Deleting the selected project also
clears Continue. Project operations are serialized across repository instances
in the same process, and stale saves cannot recreate a deleted project. This
does not synchronize other processes or make deletion atomic across files;
a process crash during deletion can leave a partial project without a warning.
Crash-safe deletion and cross-process coordination remain unimplemented.

The default autosave milestone is every accepted diagonal leg, including an
incorrect stitch. The advanced `COMPLETED_CORRECT_COLOR_ROW` option is an
autosave-only policy: removals and incorrect work remain in memory and manual
checkpoints remain available at all times. The exact color-row and color-lock
interaction is governed by issues #90 and #66 and is not inferred here.
Restoring a project resumes the settings from the last successfully persisted
state, not the newest unreadable or failed state.

The editor uses the selected working project. On entry it restores saved
gameplay mode, acceptance policy, and the other persisted quick settings.
Changes to quick settings and semantic progress are saved immediately; current
settings are also included when leaving the editor. Continue remembers the
last opened project in app preferences; it does not yet have the crash-safe
index or write ordering proposed below. Previously used per-pattern working
files are not shown or migrated in the new menu; they are left untouched.
The stakeholder confirmed that the unreleased single-user app can start with
fresh projects. Normal protection for unvalidated project files still applies.

A live autosave failure must leave unsaved work visible, pause gameplay, expose
retry, and never be reported as success; this behavior remains to be implemented
in the editor under #121. A pending-write marker records an attempted sequence
and start time, but is not a crash-safe record. An atomic `.new`/`.bak`
replacement or reboot may leave a readable older file; that evidence proves only
that a write was attempted, not which work was lost. The current editor does not
consume that marker to display a warning. A readable legacy/current file can
remain a fallback to the latest successfully persisted state.

Restoring a checkpoint first creates a separate `RECOVERY` checkpoint containing
the complete replaced working state. If recovery preservation fails, restore
aborts before replacing the working state and leaves the original checkpoint
unchanged. The stronger flush and crash-safety guarantees below are not yet
implemented.

### Proposed save coordination (#124, implementation in #121)

The following is a design target, not a description of current guarantees.
The existing marker is written with `writeText`, marker deletion is unchecked,
and project locking is process-local. These mechanisms do not provide the
protocol below.

**Serialization and ordering.** Route every operation affecting a project
(including restore, checkpoint creation, replacement and retry) through one
coordinator. Use a shared in-process per-project mutex and an exclusive
cross-process file lock for the same stable project ID, held across reading,
validation, sequence assignment and the complete write transaction. All
writers must cooperate; neither a repository-instance monitor nor an advisory
file lock protects against non-cooperating writers. Lock acquisition, I/O and
sync failures are errors, never successful saves.

Within the lock, compare the snapshot's expected project generation and base
sequence against the validated durable working state. Reject a stale snapshot
rather than allowing it to overwrite newer work; resolve it explicitly in the
editor before retrying. Allocate the next sequence from the durable state,
not from a timestamp or a caller's cached counter. A coordinator orders accepted
editor snapshots, so a delayed retry cannot supersede a later edit or restore.
After a failure, keep the newest unsaved snapshot visible and pause edits until
the user retries or explicitly resolves the failure; never retry an obsolete
snapshot after a project switch. A switch waits for, or explicitly resolves,
the old project's pending operation before admitting operations on the new
project. Session/generation tokens fence late callbacks from updating the
newly selected project. Operations that also update the Continue index acquire
the global index lock before the project lock; operations holding only a project
lock must never acquire the global lock later.

**Write and recovery protocol.** While holding the project lock, first validate
the current working file and preserve any unvalidated artifacts only through
the separately confirmed replacement path. Give each logical operation a
unique ID and intended next sequence. Write a versioned pending record
containing the project identity, operation ID, base sequence and intended
sequence to a temporary file; flush and sync its contents, atomically publish
it, and sync the parent directory before starting the working-state replacement.
If any step fails, do not claim the marker or save is durable. Then write the
complete snapshot, including the operation ID and intended sequence, to a
temporary file, flush and sync it, atomically replace the working file, and sync
the parent directory. For a working save, durably update the Continue index as
described below before acknowledging the operation and removing the pending
record. Sync the directory after removal; if cleanup fails, the marker may
reappear and must be reconciled on the next open. Cleanup is not permission to
report a failed snapshot as saved.

On open, under the same lock, validate the marker and all candidate artifacts
without destroying unreadable bytes. If the durable working state has the
marker's operation ID and sequence, the working commit completed: reconcile
the Continue index before durably removing the marker, without a loss warning.
If the validated working state is still at the marker's base sequence, an
attempt started but completion is unknown: retain the latest valid state and
warn that newer work **may** not have been saved. A malformed marker,
mismatched identity, unexpected sequence, or conflicting candidates requires
an explicit recovery error, not a guessed ordering or silent cleanup. Retry
must be idempotent by operation ID; it must not overwrite a newer sequence or
duplicate a checkpoint.

These guarantees depend on successful file and directory synchronization and
the filesystem honoring the required atomic rename and sync semantics.
Implementation must use APIs that surface failures and verify support on the
target Android versions; `AtomicFile.finishWrite` alone is not evidence that
the whole protocol succeeded. A crash before the pending record is durable, or
before an edit is submitted to the coordinator, may leave no evidence of that
edit. The advanced row milestone intentionally leaves intermediate work
unpersisted; its loss is not detectable merely from a clean working file.
No protocol can reconstruct work that was never durably recorded.

**Restore and project selection.** Capture the editor's complete current
in-memory state, including unsaved edits and settings, before restore. Under
the project coordinator, validate the selected checkpoint, then durably create
a distinct recovery checkpoint from that captured state before committing the
restored working snapshot. If preservation fails, leave both the editor state
and working file unchanged. If the subsequent replacement fails, retain the
recovery checkpoint and editor state, report the failure, and reconcile the
operation ID before retrying; the replacement may already have reached disk.
The current restore API accepts this in-memory state, but it does not yet
provide the operation IDs or durable ordering described here.

Continue needs a durable last-successfully-worked project reference, updated
only after a successful project commit; use a serialized, atomically persisted
index rather than filesystem timestamps. Serialize working commits across
projects under the global index lock and include their global order and
operation ID in the pending record and committed snapshot. Do not start a later
working commit while an earlier index update is unresolved. On restart, reconcile
any committed pending operation under that lock before choosing Continue; a
failed index update must be surfaced without claiming Continue was updated.
Startup validates the referenced project and exact pattern revision; a missing
or invalid target is an explicit error, not an empty project or a silently
selected alternative. The precise project and checkpoint presentation remains
a design hypothesis from #111.
Existing v1/v2 migration is implemented, but migration is no longer a product
requirement; this does not authorize discarding unvalidated files.

**Validation required for implementation.** Inject failure or process death
before and after each marker, snapshot, rename, directory-sync and cleanup
boundary; check the resulting state and warning independently. Exercise stale
markers, malformed records, corrupt/unsupported artifacts, sync and cleanup
errors, and an interruption before marker publication. Race separate repository
instances and processes, stale retries, rapid edits, switches and restore;
assert a lower sequence never replaces a higher one. Test restore with unsaved
edits, failed recovery creation, failed replacement and repeated retry, ensuring
the source checkpoint and visible work survive. Test Continue across restart,
index failure, unavailable pattern revisions and multiple projects sharing a
pattern. Include device/filesystem interruption tests; unit fakes alone cannot
establish power-loss durability.

Pattern definitions should initially ship as versioned app assets, preferably JSON with a documented schema.

## 13. Pattern asset format

V1 uses independently run-length-encoded rows rather than one object per
stitch. A stitch is a square grid cell, not a screen pixel. The built-in
heart lives at `app/src/main/assets/patterns/heart.json`. Example:

```json
{
  "schemaVersion": 1,
  "id": "heart-001",
  "revision": 1,
  "name": "Heart",
  "width": 4,
  "height": 2,
  "palette": [
    { "id": "1", "argb": "#FFE53935", "name": "red" }
  ],
  "rows": [
    "0x4",
    "0x1 1x2 0x1"
  ]
}
```

The format contract:

- All fields shown are required; unknown or duplicate fields, trailing content,
  malformed JSON, and unsupported schema versions are errors. Field order is
  not significant.
- `id` is the stable pattern identity, and positive integer `revision` identifies
  its content revision. Increment the revision for changes affecting progress;
  saves must identify both. `schemaVersion` versions the file format separately.
- Pattern `id`, `name`, and each palette `name` are nonblank strings of at most
  256 characters. Palette IDs are positive decimal strings from `"1"` through
  `"256"` and must be contiguous from `"1"` to the palette size. They identify
  colors independently of their names or array order. `argb` is `#` followed by
  eight hex digits in alpha-red-green-blue order.
- Width and height are integers from 1 to 4096. `rows` contains exactly `height`
  strings, top to bottom. Columns go left to right. A row is space-separated
  `indexxcount` runs, such as `0x4` for four empty cells. Index 0 is empty;
  indexes 1 through the palette size refer to the palette entry with the
  matching `id`. Counts are positive decimal integers and their sum must equal
  the width. Adjacent runs may have the same index.
- The palette can have 0–256 entries. A colored cell is a full cross-stitch
  target; player progress on visible connections is stored separately.
  Dimensions, indexes and counts are independent of zoom and display resolution.
- The loader limits the source to 8,388,608 characters, each encoded row to
  36,864 characters, and the pattern to 1,000,000 runs. It rejects invalid
  content with an `InvalidPatternException`; built-in asset errors include the
  asset path. It never silently substitutes an empty pattern.

The in-memory representation retains runs, rather than allocating an object per
cell. JSON is read sequentially; independent rows do not provide random access
to the file. The limits bound resource use, so a noisy 4096×4096 image may need
downsampling or a future format. A future importer can crop/resize and quantize
an image to a palette and the same grid, leaving the original image and import
settings separate. Photo picking and conversion are not part of v1. A future
schema version can add other encodings or stitch types without changing v1.
Gson is used for strict streaming JSON parsing on Android and the JVM.

## 14. State management

Use a screen-level ViewModel exposing immutable UI state, for example:

```kotlin
data class PatternUiState(
    val pattern: Pattern,
    val progress: PatternProgress,
    val selectedColorId: String,
    val viewport: ViewportState,
    val activeStroke: ActiveStrokeUiState?
)
```

User actions become events/intents handled by the ViewModel or delegated controller. Avoid letting individual Composables mutate domain objects.

## 15. Testing strategy

### 15.1 Unit tests: highest priority

Gesture recognition must have tests for:

- all four valid corner-to-opposite-corner directions
- start/end just inside tolerance
- start/end just outside tolerance
- strokes too short
- mostly horizontal/vertical strokes
- multi-cell strokes
- noisy but valid diagonal movement
- cancellation when another pointer appears
- zoom-independent classification using normalized coordinates

Game-domain tests:

- first leg changes EMPTY to corresponding half state
- complementary leg completes stitch
- duplicate leg behavior
- color validation policy
- completion calculation
- serialization round trip

### 15.2 Compose/instrumentation tests

Cover:

- palette selection
- loading/restoring sessions
- navigation between screens
- visible state after accepted/rejected input where practical

### 15.3 Physical-device testing

This is essential. Emulator mouse input cannot validate the core UX.

Test at minimum:

- small phone
- large phone
- tablet if available
- finger input
- stylus input when available

Amanda's subjective evaluation is the primary acceptance test for the prototype.

## 16. Accessibility and ergonomics

- Do not rely on color alone to identify thread; include symbols/labels.
- Maintain adequate UI-target sizes for palette/control buttons.
- Support landscape and portrait eventually, but MVP can prefer portrait if needed to reduce scope.
- Allow haptics to be disabled.
- Consider left-handed use; controls should not assume a right-handed thumb.
- Avoid tiny required corner targets by performing tolerance/snap logic in normalized cells.

## 17. Security and privacy

MVP requires no network permissions and no account data. Keep it that way unless a feature requires otherwise.

When photo import is introduced, use Android's system photo picker rather than broad storage permissions where possible.

If telemetry is added later, make it explicit and evaluate whether interaction traces can remain local or be aggregated without retaining user content.

## 18. Repository structure

A simple starting structure:

```text
/
|-- README.md
|-- docs/
|   `-- ARCHITECTURE.md
|-- app/
|   `-- src/
|       |-- main/
|       |   |-- java/.../
|       |   |   |-- domain/
|       |   |   |-- input/
|       |   |   |-- rendering/
|       |   |   |-- persistence/
|       |   |   `-- ui/
|       |   `-- assets/patterns/
|       `-- test/
|-- gradle/
`-- .github/
    |-- copilot-instructions.md
    `-- ISSUE_TEMPLATE/
```

Keep the first project single-module unless build times or reusable boundaries demonstrate a reason to split modules. Package boundaries give enough architectural separation initially.

## 19. GitHub Copilot working conventions

Add `.github/copilot-instructions.md` early. Suggested project rules:

- Kotlin is the implementation language.
- Prefer Jetpack Compose over XML layouts.
- Domain and gesture-recognition code must remain Android-framework-independent where practical.
- Do not introduce a new dependency without documenting why it is needed.
- Every gesture-recognition behavior change requires unit tests.
- Do not silently change pattern/save schemas.
- Keep constants such as gesture tolerances centralized and named.
- Favor straightforward code over generalized frameworks until there are at least two concrete use cases.
- MVP is offline-only; do not add analytics, ads, accounts, or network services.
- Build and test before declaring an issue complete.

## 20. Proposed milestones and GitHub issues

### Milestone 0: Repository/bootstrap

**Issue 3 - Bootstrap Android project**
- Kotlin
- Jetpack Compose
- minSdk 26
- basic CI build/test workflow
- package structure
- initial README

**Issue 4 - Add AndroidX Ink spike**
- Render an in-progress finger stroke on a blank Compose screen.
- Confirm acceptable latency on a physical Android device.
- Record chosen Ink version and required modules.
- No game logic yet.

**Issue 5 - Establish Copilot/project contribution instructions**
- Add `.github/copilot-instructions.md`.
- Add issue/PR templates if useful.
- Document build/test commands.

### Milestone 1: Domain and pattern

**Issue 7 - Implement core stitch domain model**
- Pattern, cells, palette, stitch state, progress.
- Unit tests.

**Issue 8 - Define/load built-in pattern JSON**
- Define schema v1.
- Parser/validation.
- Add 20x20 heart.
- Failure behavior for invalid assets.

**Issue 9 - Render static pattern grid**
- Fabric/grid.
- Pattern hints.
- Existing stitch states.
- No touch interaction required.

### Milestone 2: Core interaction

**Issue 11 - Implement coordinate transformation service**
- screen -> board -> cell-local
- inverse transform tests
- handling boundaries
- Reuse the board layout geometry already used by rendering; keep transform ownership centralized.

**Issue 12 - Implement geometric stitch recognizer**
- classify `/` and `\`
- corner tolerance
- minimum traversal
- rejection reasons
- dense unit-test suite
- Keep the API/configuration Android- and Ink-independent; path-deviation rejection remains optional.

**Issue 13 - Connect live stroke input to recognizer**
- input lifecycle
- transient rendering
- cancellation
- accepted/rejected callback
- Preserve single-pointer ownership and forward accepted geometry to the domain transition API.

**Issue 14 - Snap accepted strokes to canonical thread**
- replace live freehand path with rendered diagonal
- transition/animation optional
- do not persist raw path
- Snap only after domain acceptance; rejected or cancelled input removes the transient preview.

**Issue 15 - Combine half stitches into X completion**
- first-leg and second-leg state transition
- duplicate behavior
- completion feedback
- Define semantic transition/duplicate behavior independently of input and rendering.

The Milestone 2 issues are appropriately scoped for the next implementation
step now that the static grid is complete. Implement coordinate conversion
before connecting pointer input; recognition can be developed and tested
independently on normalized cell-local points. Implement the half-stitch
transition API before or alongside input integration, even though its issue
number follows #13: integration needs a domain operation to apply an accepted
leg, and snapping depends on the resulting semantic progress. Keep
wrong-color and stitch-order choices as separate gameplay policies, not
recognizer rules; wrong-color policy is tracked in Milestone 3.

### Milestone 3: Playable prototype

**Issue 17 - Implement thread-color palette**
- current color selection
- accessible color labels/symbols
- indication of current selection

**Issue 18 - Define wrong-color policy and implement it**
- Implement separate strict-assist and freeform acceptance modes.
- Strict assist requires the selected palette color to match the target.
- Freeform accepts any palette color, for on-device testing and experimentation.
- Keep geometry configuration and color acceptance in domain-policy code,
  while recognizer and progress-domain code remain independently testable.

**Issue 19 - Add pinch zoom and two-finger pan**
- navigation claims multi-touch gestures
- active stitch is cancelled when second pointer enters
- bounded zoom/pan

**Issue 20 - Add haptic/visual feedback**
- half-stitch
- completed X
- rejected stroke
- user setting to disable haptics

**Issue 21 - Persist and restore progress**
- local repository
- save on semantic state changes
- restore after process/app restart
- version saved format

### Milestone 4: Amanda validation build

**Issue 23 - Produce first installable prototype**
Acceptance criteria:
- launches directly into the heart pattern or has a one-tap start
- user can select thread color
- user can physically draw both diagonals
- accepted stitches snap cleanly
- pinch/pan works without unwanted stitches
- progress survives restart

**Issue 24 - Conduct UX test and capture tuning decisions**
Evaluate:
- corner tolerance
- minimum traversal
- live-stroke magnetism
- cell size/zoom
- haptic strength
- wrong-color behavior
- stitch-order rules

Record decisions as architecture/config updates rather than undocumented code tweaks.

## 21. Definition of MVP done

The MVP is done when Amanda can install the APK on her Android device, open the included heart pattern, choose a thread color, zoom/pan naturally, draw both legs of individual cross stitches with her thumb, receive understandable feedback for good/bad gestures, close the app, reopen it, and continue where she stopped.

The MVP is **not** defined by app-store publication or breadth of content. Its purpose is to validate whether literal finger-drawn stitching is enjoyable.

## 22. Future architecture considerations

Only pursue these after validating the core interaction:

1. DMC floss catalog and symbols.
2. Multiple built-in patterns and browsing.
3. Photo-to-pattern conversion with palette quantization.
4. Imported pattern formats.
5. Backstitch and specialty-stitch recognizers.
6. Free-stitch/sandbox mode.
7. Difficulty/assist modes.
8. Undo/redo/history.
9. Cloud backup/sync.
10. Pattern authoring tools.
11. Achievement/progression systems.
12. Tablet-optimized workspace.

If specialty stitches appear, extend the semantic stitch primitives instead of encoding each possible combination as a separate state.

## 23. Architecture decisions to record as ADRs

Create Architecture Decision Records when these are resolved:

- **ADR-001:** Native Android/Compose versus game engine. Proposed: Native Android/Compose.
- **ADR-002:** AndroidX Ink versus direct MotionEvent/Compose pointer rendering. Proposed: Ink for transient drawing behind an abstraction.
- **ADR-003:** Gesture recognition strategy. Proposed: deterministic geometric recognizer, no ML.
- **ADR-004:** Persist semantic stitches, not raw stroke geometry.
- **ADR-005:** Pattern schema and versioning.
- **ADR-006:** Wrong-color and stitch-order gameplay policy after user testing.

## 24. First implementation slice

The smallest vertical slice worth building is:

> Display one 5x5 grid; let the player draw `\` and `/` in one target cell; recognize each gesture; snap it to canonical thread; mark the X complete.

No persistence, palette, pattern loader, or navigation is necessary for that spike. If this interaction does not feel good on a physical device, solve that before building the rest of the application.

Once the slice works, expand to the 20x20 heart and Milestone 3 features.

## 25. References

The initial architecture is based on current Android platform capabilities reviewed during project ideation:

- Android Developers: AndroidX Ink API for high-performance, low-latency freehand drawing and its wet-ink/dry-ink model.
- Android Developers: Android `MotionEvent`/pointer input lifecycle, including down, move, up, cancellation, multiple pointers, and stylus data.
- Google Play review of existing cross-stitch applications including Cross-Stitch World, Cross Stitch: Color by Number, Cross Stitch King, and Cross Stitch Party. These products informed the product hypothesis that physically drawing the diagonal stitch is meaningfully different from tap-to-fill interaction.

Before implementation, pin actual AndroidX/Compose dependency versions from current Android Developers/AndroidX release documentation rather than copying versions from this design document.
