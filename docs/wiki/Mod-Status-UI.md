# Mod status UI (M key) — design

A client-only screen, opened with **M**, that answers "did this mod load, was it translated, what degraded, and whose
problem is it?" for a hybrid pack (native 1.21.1 mods + translated 1.20.1 mods). Read-only: it never changes the
layer or a mod, and it contains no per-mod branch — every row comes from a report or an event. Back to [Home](Home.md).

**Status (2026-12-10): milestone 4 implemented.** M opens the screen (the pause menu has a button too); the list can be
searched and is filtered by T (translated), N (native) or All, defaulting to translated only; Overview / Problems / Mixins /
Data / Registry / JEI / Raw are built from the loader's per-jar report and runtime probes, with aligned label/value rows and
Chinese labels; strings exist in `en_us` and `zh_cn`. The report is written inside the translated jar and as
`<translated jar>.report.json` beside it (the cache pruner keeps the sidecar; the runtime reads it first).

Milestone 2 adds the live event ring (`core/status/StatusEvents`, side-neutral so shared producers can feed it on a server
too) and its producers: soft-linked symbols that run, the degraded-behaviour channel (including mixin injectors that did not
apply), the runtime problem collector, the layer's own mixin audit at the title screen and server start, and the key-conflict
detector. The Problems tab shows per-mod and layer-wide events; the Mixins tab shows the structured mixin report (selectors,
`@At` points, relocated hooks, dropped targets/classes) plus live events. The loader report gained a `mixins` object. A key
conflict offers "Rebind to Alt+key", which moves only the layer's binding and persists `ui.statusKey`/`ui.statusKeyModifier`;
`/legacyconnector status [mod]` opens the screen (optionally filtered to a mod); F5 re-reads the reports.

Milestone 3 adds content health: the loader report gained a structured `data` object (converted recipe/loot/tag/model counts);
the **Data** tab shows it plus the runtime missing-texture/model and dropped-recipe counts from `LegacyProblems`; the
**Registry** tab shows block/item/entity-type/block-entity-type counts for the mod's namespaces from `RegistryProbe` (one
off-thread count, cached); the **JEI** tab shows the recipes JEI displays per namespace through `compat/jei/JeiProbe` (installed
by the layer's JEI plugin, side-neutral so the screen loads without JEI); the Overview tab shows the cache file, size, digest,
translation time/version and a stale warning (`StatusReportIndex` reads the sidecar and the provenance on its worker). Ctrl+C
copies the selected mod's raw report JSON. Milestone 4 adds the responsive tab wrap, the truncated label column, and a
dynamic text scale: `ui.scale = auto` caps the effective GUI scale at 3 (a bigger window no longer makes the text huge),
`-`/`=` change it inside the screen (saved to the config), and a numeric value is applied on top of the GUI scale. It also
adds the unit tests and the scripted client scenario described under phases.

Verified 2026-12-10 in a real client (the `run-screenshots` control session, 5 translated + 10 native mods): the screen opens,
the Mixins tab reads the new structured report, live events show the mixin audit and the degraded-mixin events, and
`/legacyconnector status <mod>` opens the screen with the filter set. Data shows 699 converted files for Bakeries; Registry shows
129 blocks / 223 items / 1 entity type / 25 block entity types; JEI shows 6798 recipes with the per-namespace split (Bakeries
203, Kaleidoscope Cookery 631, vanilla 5425, ...); the cache section shows the path, 1.37 MB, digest, translation time and
version; copying produced the 3514-character raw JSON on the clipboard. The list dot is the **load status** only; a name
followed by `!` means the jar loaded but some features are degraded, and the Overview tab states "Load status" and "Feature
health" separately. The scripted scenario `status-ui-1201` passes on a pack with Bakeries + JEI (screen opens, report /
registry / events / JEI probes populated, all tabs screenshotted), and `StatusEventsTest`, `StatusReportTest` and
`StatusLangTest` pass. Not exercised: the Alt+key rebind button (the acceptance pack has no key conflict), F5 refresh, the
Ctrl+C key binding itself (the copy method was called directly), and a mod whose load actually failed.

## 1. Goals and non-goals

Goals:

- one screen for translation, mixin, data, asset, registration and JEI health, per mod and globally;
- the same screen works without legacy mods (native pack: only the basic mod list);
- key conflicts are detected and explained, never silently resolved;
- the screen itself is native 1.21.1 code in the runtime; it does not go through the 1.20.1 lane.

Non-goals:

- no auto-fix, no config rewriting, no "patch this mod" button;
- no per-mod explanations or dedicated categories (the **No special-casing** rule);
- not a replacement for `logs/latest.log`; it links to and copies from it;
- no server-side component or packets.

## 2. Entry points and the M key

- `KeyMapping key.legacyconnector.status`, default **M** (`InputConstants.KEY_M`), category
  `key.categories.legacyconnector`, registered on the mod bus (`RegisterKeyMappingsEvent`). `ClientTickEvent.Post`
  opens the screen when `consumeClick()`, no other screen is open and no world-load overlay is active.
- At `FMLLoadCompleteEvent` (client) scan `Minecraft.getInstance().options.keyMappings` for mappings with the same key
  and a compatible `KeyConflictContext`. On a conflict:
  - log one warning naming the other mapping;
  - record a `key_conflict` problem shown as a banner in the screen;
  - leave every binding untouched. Pressing M may trigger both actions (for example Xaero's minimap also uses M);
    the banner says so and points at Controls.
- **Guaranteed entries** that do not depend on M:
  - a button on the pause screen (`ScreenEvent.Init.Post` when the screen is `PauseScreen`; removed/added with the
    screen lifecycle), and
  - the client command `/legacyconnector status [mod]` (`RegisterClientCommandsEvent`).
- Config keys in `config/legacyconnector.properties`: `ui.statusKey` (default `key.keyboard.m`),
  `ui.statusKeyModifier` (`none`/`alt`/`shift`/`ctrl`, default `none`) and `ui.scale` (default `auto`: no larger than
  effective GUI scale 3, so a big window does not make the text huge; a number 0.5 to 1.5 is applied on top of the current
  GUI scale). Inside the screen, `-` and `=` change the scale and save it. A banner button "Rebind to Alt+M" changes
  **only** the layer's mapping (and persists the config) when the user asks; the other mod's binding is never touched.

## 3. Screen

```
+--------------------------------------------------------------------------------------+
| Modscape status   MC 1.21.1 / NeoForge 21.1.267 / layer 0.5.2   [search…] [Refresh] |
| [!] M is also bound to Xaero's map — open Controls to change one side                |
+-------------------+------------------------------------------------------------------+
| All | Problems |  | Overview | Problems | Mixins | Data & assets | Registrations | Raw|
| Translated        |                                                                  |
|                   |  Bakeries 1.20.1-1.3.6                        translated  warn   |
| > bakeries    w   |  -----------------------------------------------------------------|
|   citadel     w   |  source 1.20.1   classes 384   unresolved 0   soft links 3     |
|   diegesis    ok  |  mixins: 9 exact, 1 dropped        data: 342 recipes late       |
|   ...             |  registrations: 28 blocks, 35 items, 0 entities, 1 block entity |
+-------------------+------------------------------------------------------------------+
| Esc close  F5 refresh  Ctrl+C copy selected  / focus search                          |
+--------------------------------------------------------------------------------------+
```

- Left: mod list with name, mod id, a **native/translated** (N/T) badge, a **load-status** dot (green loaded, red failed) and a
  `!` after the name when the jar loaded but some features are degraded (the Overview tab states load status and feature
  health as separate rows); filter chips
  **T translated / N native / All** (default T translated only) and a search box (name/id). Selection shows the
  detail pane.
- Right tabs:
  - **Overview**: source version, translated jar/cache path, cache hit/stale, class count, unresolved/soft-link
    counts, registration counts, JEI recipe count (when in a world), late recipe pack file count, health summary.
  - **Problems**: per-mod and a global view; grouped by severity; one row per distinct problem with count and first
    sighting; selectable detail with the exact symbol/target and a copy button.
  - **Mixins**: classes, selectors (exact/re-signed/remapped/relocated/dropped/unproven), `@At` results, relocated R
    hooks and their runtime hook type, live "not applied" injections.
  - **Data**: data/resource conversion counts from the report, plus the runtime missing textures/models and dropped
    recipes recorded by `LegacyProblems` (with sample subjects).
  - **Registry**: block/item/entity-type/block-entity-type counts per namespace (`RegistryProbe`).
  - **JEI**: whether JEI is installed and running, and the recipes it shows per namespace (`JeiProbe`).
  - **Cache** (in Overview): the translated file, size, digest, translation time/version and a stale warning.
  - **Raw JSON**: the mod's report section, for pasting into an issue.
- Footer hints: Esc close, F5 rebuild the snapshot, Ctrl+C copy the selected text, `-`/`=` change the text scale
  (saved as `ui.scale`), `/` focus the search.
- Screen pauses single-player (default `isPauseScreen`); multiplayer does not pause. All strings in
  `assets/legacyconnector/lang/en_us.json` and `zh_cn.json`.

## 4. Static data: the translation report

The loader writes `META-INF/legacyconnector/report.json` into every translated jar (next to
`mixin-hooks.json`) and the same bytes to `<translated jar>.report.json` beside the cached jar. The cache pruner keeps
the sidecar with `.links`/`.synth`/`.risk`; the runtime reads the sidecar first and falls back to the entry inside the
jar. Native mods get only `ModList` metadata. Bounded: all counts exact, detail lists truncated (for example the first
50 symbols per kind).

```json
{
  "schema": 1,
  "layerVersion": "0.5.2",
  "mods": [{
    "id": "bakeries", "name": "Bakeries", "version": "1.20.1-forge-1.3.6",
    "sourceVersion": "1.20.1", "fileName": "bakeries-1.20.1-forge-1.3.6.jar",
    "translatedJar": "run/.legacyconnector/cache/bakeries-….jar",
    "cacheHit": true,
    "classes": 384, "unresolved": 0,
    "softLinks": {"classes": [], "methods": ["…"], "fields": ["…"], "sites": 3},
    "mixins": {"classes": 9, "exact": 9, "repaired": 0, "remapped": 0, "relocated": 1,
                "dropped": 1, "unproven": 0, "notes": ["…"], "hooks": ["…"]},
    "data": {"total": 699, "counts": {"recipe_result": 120, "plural_dir": 388, "model_loader": 10, "…": 0}},
    "assets": {"lost": 25, "missingInMod": 58},
    "accessTransformer": 3,
    "notes": ["…"]
  }]
}
```

- The loader keeps writing `legacyconnector-report.txt` for humans; both come from the same stats objects
  (`Forge1201Transformer` result notes, `Mixin1201.Stats`, `DataConverter1201.Stats`, `ResourceCheck` counts where
  available).
- The runtime treats the JSON as untrusted input: unknown fields ignored, strings length-capped, lists truncated,
  parse failure becomes one `report_unreadable` problem, never a crash.

## 5. Runtime events

`StatusEvents` is a bounded, thread-safe ring buffer of immutable events:

```text
{severity, category, mod, code, summary, detail, symbol, count, firstSeen}
```

Deduplicated by `mod + code + symbol`, incrementing `count`. Producers (each already has a log point; the event is
added next to it and does not change behaviour):

- `SoftLink1201Runtime.unresolved` — first execution of a missing symbol (`layer-runtime`, error);
- the degraded report (mixin not applied, feature dropped) — `layer-runtime`, warn/error;
- the layer's own mixin audit (applied/not applied/not checked) at title screen and server start;
- the model-bake `Problems` scan (missing texture/model);
- the registration probe (once, off-thread);
- the JEI bridge/plugin report when JEI is present;
- the key-conflict detector.

Severity: `fatal` (mod or feature could not load), `error` (a call throws when used), `warn` (degraded but safe),
`info` (counts, relocations, cache hits). Categories: `layer-translation`, `layer-runtime`, `mod-resources`,
`downstream-api`, `environment`, `unknown`. The UI never guesses "fix this mod"; it states the fact and the category,
for example "soft-linked symbol executed: this feature fails" or "the mod's own jar lacks the model".

## 6. Registries, JEI, cache

- **Registrations** (`RegistryProbe`): on first open, a worker counts `BuiltInRegistries` block/item/entity type/block
  entity type entries by namespace; the screen shows a loading row and swaps in the snapshot on the client thread. No
  per-frame iteration; F5 recounts.
- **JEI** (`compat/jei/JeiProbe`): only if JEI is loaded (soft check by mod id): the layer's JEI plugin installs the runtime
  and a counter; the screen shows the recipes JEI displays per namespace once a world is open, otherwise "enter a world".
  `JeiProbe` imports no JEI type, so the screen loads without JEI.
- **Cache** (`StatusReportIndex`): the translated jar path, size, digest (first 16 hex), translation time and translator
  version from the provenance, plus a stale warning when the sidecar report is older than the jar (the known "old
  translation survived a cache delete" trap).

## 7. Failure classification

Every problem carries a category and a one-line "what it means":

| category | example | wording |
|---|---|---|
| `layer-translation` | selector dropped, `M` row not provable | "the injection was not translated; that part of the mod does nothing" |
| `layer-runtime` | soft-linked symbol executed, mixin not applied | "the call throws when this feature runs" |
| `mod-resources` | missing texture/model in the mod's own jar | "the mod jar does not contain this asset" |
| `downstream-api` | addon calls an old API of a target mod that changed | "the addon targets an older version of the target mod; porting it is the addon's job" |
| `environment` | key conflict, missing dependency, stale cache | "configuration/environment issue" |
| `unknown` | unclassified failure | "see the log" |

No problem text may contain a mod-specific workaround.

## 8. Architecture

- Runtime (all client-only, native 1.21.1):
  - `ui/LegacyStatusScreen` — screen shell, tabs, list, search, key handling.
  - `ui/StatusReport` / `ui/StatusReportIndex` — immutable model; loads each legacy jar's report on a worker.
  - `core/status/StatusEvents` — the bounded, deduplicated ring of live events. Deliberately side-neutral (no Minecraft
    imports) so `Degraded`, `LegacyProblems`, the soft-link runtime and the mixin self check can feed it on a dedicated
    server; only the client screen reads it and nothing is sent over the network.
  - `ui/StatusUi` — key mapping (from `ui.statusKey`/`ui.statusKeyModifier`), pause-screen button,
    `/legacyconnector status [mod]`, the conflict scan and the Alt+key rebind. UI classes must never load on a dedicated
    server.
  - `ui/RegistryProbe` — per-namespace block/item/entity-type/block-entity-type counts on a worker, cached once.
  - `ui/StatusReportIndex` — reads each sidecar/provenance on its worker and attaches the cache facts (path, size, digest,
    translation time, stale flag) to the report.
  - `compat/jei/JeiProbe` — side-neutral hand-off from the JEI plugin to the screen (runtime present, per-namespace recipe
    counts computed once); it imports no JEI type, so the screen loads on a pack without JEI.
- Loader: `transform/TranslationReport1201` (serializes the stats already collected in `Forge1201Transformer`, including
  `Mixin1201.Stats` as the `mixins` object and `DataConverter1201.Stats` as the `data` object) writing
  `META-INF/legacyconnector/report.json`.
- No new mixins: pause-screen button via `ScreenEvent.Init.Post`, key via `RegisterKeyMappingsEvent`, command via
  `RegisterClientCommandsEvent`.
- Threading: report parsing and registry counting off the render thread; the screen renders immutable snapshots and
  is refreshed with `Minecraft.execute`.
- Localization: `assets/legacyconnector/lang/en_us.json`, `zh_cn.json`; no hardcoded visible strings.

## 9. Phases and acceptance

- **M1 — foundation (done 2026-12-09).** Key mapping + `LegacyStatusScreen` skeleton + `report.json` emission/read +
  Overview, Problems (static) and Raw tabs; mod list and search; pause-menu entry.
  *Acceptance:* with the current hybrid pack, M opens the screen; native and translated mods are listed; translated
  mods show class/unresolved/soft-link/mixin/data counts; no crash when no legacy mod is installed; opening is
  instantaneous (no frame-time spike).
- **M2 — live health (done 2026-12-10).** `StatusEvents` and producers (`SoftLink1201Runtime`, `Degraded`, `LegacyProblems`,
  the mixin audit, key conflicts); Mixins tab with the structured `mixins` report; load status and feature health shown
  separately; key-conflict banner and "Rebind to Alt+key"; `/legacyconnector status [mod]`; F5 refresh. *Acceptance:* with the
  hybrid pack, the Mixins tab shows the per-jar selectors and live injector events; a failing jar is red in the list while a
  degraded one is green with `!`; the command opens the filtered screen; no crash without legacy mods.
- **M3 — content health (done 2026-12-10).** Data tab (`data` report object + runtime `LegacyProblems`), Registry tab
  (`RegistryProbe`, off-thread), JEI tab (`JeiProbe`), cache/stale section in Overview, Ctrl+C copy of the raw report.
  *Acceptance:* with the hybrid pack, a translated mod shows its converted-file counts, registry counts, JEI recipe counts,
  the cache digest/stale state, and copies its raw JSON; no JEI on the pack opens the tab with an explanation instead of a
  crash.
- **M4 — polish (done 2026-12-10).** Tabs wrap to a second row when they do not fit (English labels can at 640 logical
  pixels); the label column is truncated instead of overlapping the value column; the text scale is dynamic (`ui.scale`,
  default `auto` caps the effective GUI scale at 3; `-`/`=` adjust it in the screen and persist it). `StatusEventsTest`,
  `StatusReportTest` and `StatusLangTest` cover the ring buffer, report parsing (load status vs feature health, mixins,
  data) and en/zh key parity. `tools/dev/verify/scenarios/status-ui-1201.txt` resets the scale, opens the screen on a pack
  with one translated mod plus JEI, asserts that the report/registry/events/JEI probes are populated, screenshots every
  tab, and checks that `=` raises and `-` lowers the zoom; it passes with
  `JAR_ROOT=<checkout> tools/dev/verify-client.sh status-ui-1201`.

Every phase: `compileJava`, `runClient` smoke, `check_mod_specific.py`, docs update.

## 10. Risks and rules

- **Key conflicts** are common (M is used by Xaero's minimap in the acceptance pack). Always surface, never steal;
  the pause-menu and command entries keep the feature reachable.
- **Scope**: the UI is client-only; server startup must not touch a UI class. JEI must be a soft dependency.
- **No special-casing**: rows are data; no `if (modId.equals(...))` anywhere in the UI or loader report.
- **Report size and safety**: counts exact, details truncated, parse failures contained.
- **Cache**: report schema changes require a loader cache invalidation (the existing cache key already includes the
  loader build; keep it that way).
- **Threading**: no registry iteration, JSON parsing or file I/O on the render thread after the screen opens.
