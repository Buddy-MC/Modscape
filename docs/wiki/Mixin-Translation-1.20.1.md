# Mixin translation (1.20.1 lane)

How the loader turns a Forge 1.20.1 mixin against 1.21.1 classes, what the table rows can express, and where the
translation deliberately stops. Back to [Home](Home.md). The 1.20.1 lane remaps a jar in place onto NeoForge 1.21.1
(there is no relocation shim); mixins are the part of a legacy mod that names game members directly, so they get their
own proof and repair pass before Mixin ever sees the class.

The same principles apply to every table in `loader/src/main/resources/legacyconnector/forward/1.20.1/`; none of them
names a mod. When an acceptance mod exposes a gap, the fix is a general row or helper (see "No special-casing" in
`CLAUDE.md`), never a branch keyed by that mod.

## Why mixins need their own translation

A 1.20.1 mixin carries selectors (`method = "hurt"`), `@At` targets, handler shapes and type descriptors for a world
that no longer exists. The generic in-place remap (SRG to Mojang for Minecraft, Forge to NeoForge for the API) already
rewrites ordinary bytecode, but mixin annotations are strings and structures that the remapper cannot see, and some
targets changed shape:

| Drift | Example | Translated by |
|---|---|---|
| Parameter added to a target | `LevelRenderer.renderLevel` gained `DeltaTracker` | `M` row: handler re-signed |
| `@At` target moved | a renamed call inside the target | `A` row |
| Target method moved to another class | 1.20.1 `SpriteLoader.loadSprite` → 1.21.1 `SpriteResourceLoader.loadSprite` | `R` row: handler relocated to a runtime hook |
| A type's class relationship changed | `ModelResourceLocation` no longer extends `ResourceLocation` | `T` row: adapter helper |
| Refmap would remap Mojang names to SRG | translated jars shipping `mixin.refmap.json` | files dropped at translation |
| A `@Shadow` member moved to a superclass | 1.21.1 moved `getRandom()` from `LivingEntity` to `Entity` | shadow retargeted to the declaring superclass |

The central proof lives in `transform/mixin1201/InjectionRepair` and `TargetRemap`; `transform/mixin1201/Mrl1201` is the
one table-driven bytecode pass that reads a `T` row today.

## The table

`forward/1.20.1/mixin-targets.tsv`, tab separated, `#` comments:

```
M  owner  name  oldDescriptor  newDescriptor  argmap  [oldReturn]  [flags]
A  owner  name  oldDescriptor  newName  newDescriptor
R  oldOwner  oldName  oldDescriptor  newOwner  newName  newDescriptor  hookType
T  oldType  newType  Helper.method
```

- `M` — a target whose parameters were reordered, removed or retyped. `argmap` has one token per old parameter: a new
  parameter index, `Class.method@N` (a static helper of the migrate package taking new parameter `N`), or
  `Class.method@` (no argument). `oldReturn` is set when the target became `void`; `flags` carries `instance` and
  `cancel=Class.method@N` (undoes caller work after the handler cancelled).
- `A` — an `@At(target)` call whose name/descriptor changed.
- `R` — an injector target that moved to another class, plus the runtime hook type that will call the handler.
- `T` — an old type, its 1.21.1 replacement and the adapter that answers the old view. Four columns; the loader's row
  parser must not skip short rows (a bug fixed on 2026-12-09: rows were skipped by a `< 6 columns` guard).

## R rows: relocating a handler

A moved target cannot be proved against the mixin's target class, so the injection is removed and re-issued by the
runtime:

1. `InjectionRepair` only considers an injector when the handler is **static**, has a callback parameter, and the
   captured parameters before the callback are **exactly** the old target's parameter list. It matches the `R` row by
   old owner and method name, removes the injector annotation and records `Counts.Hook(class, method, desc, type)`.
2. `Forge1201Transformer` copies the whole mixin class into a sibling package (`/mixin/` → `/legacyhook/`), removes
   `@Mixin`, makes the relocated handler `public static`, and writes
   `META-INF/legacyconnector/mixin-hooks.json` into the translated jar:
   `{"sprite_load":[{"class":".../legacyhook/FooMixin","method":"onLoadSprite","desc":"..."}]}`.
   The helper copy keeps the class's other fields and methods; the loader remaps the class's own references to the
   helper (`SimpleRemapper`), so the copied code resolves inside the helper.
3. A small layer mixin calls the runtime at the new pipeline's equivalent point. For `sprite_load` that is
   `LegacySpriteLoadHookMixin`: the future returned by `SpriteLoader.runSpriteSuppliers` is wrapped with
   `LegacySpriteHooks.applyAll`, which loads each manifest through the mod's `ModuleClassLoader` and invokes the handler
   with the new pipeline's `SpriteContents` in a `CallbackInfoReturnable`.
4. A helper is a normal class in the mod's module, so the runtime finds it through the module layer and the merged
   mixin code resolves the same class through ModLauncher's delegation. The helper's fields can therefore be read from
   the game class without a second copy.

### Shared static state

Copying the class duplicates its static fields, and Mixin merges the **original** mixin's fields and `<clinit>` into the
target. A mixin that has more than one handler then ends up with two states: the relocated handler writes the helper's
map, while the handler left behind (a `@ModifyVariable` at `stitch` that appends the accumulated sprites) reads the
target's copy — an accumulator nobody consumes. The fix is generic:

- the helper owns the state: its static fields lose `private`/`final` and become `public static`;
- every `getstatic`/`putstatic` of a **declared static field** (`@Shadow` fields excluded — those belong to the target)
  in the original mixin class is redirected to the helper, except inside `<clinit>`;
- the mixin's own `<clinit>` stays where it is (it initialises the copy Mixin merges into the target, now unused), and
  the helper's own `<clinit>` initialises the shared copy when the helper is loaded.

Ordering is safe for the sprite case because the helper is initialised before the first hook call and the state is
written after class initialisation. A state field whose initialiser depends on the target's instance or on load order
is a design smell: keep such a handler in the mixin instead of relocating it.

## T rows: adapting a changed type

`T  oldType  newType  Helper.method` says "code written against `oldType` needs this adapter when it reaches the new
type". `Mrl1201` applies the `ModelResourceLocation → ResourceLocation` row to any class whose `@Mixin` targets
`ModelBakery`:

- same-class helpers whose first parameter is the old key type are widened to `Object` (both are objects) and their
  call sites are updated;
- `checkcast ResourceLocation` used on a map key becomes a cast to the record (`oldType`);
- instance calls on the new type get `Helper.method` inserted first — `ModelLocationCompat.id` returns the record's
  `ResourceLocation` view (or the value itself when it is already plain).

The pass is table-driven: the adapter is a hand-written, **type-named** helper in the migrate package, not a per-mod
class. A new `T` row needs its adapter written and reviewed like any other migration helper.

## Refmaps

A 1.20.1 jar's mixin config names a refmap, and the refmap maps the annotation's Mojang names to SRG for production.
1.21.1 runs with Mojang names, so the loader removes the config's `refmap` entry. That alone is not enough: with the key
absent Mixin falls back to the default `mixin.refmap.json`, and a jar that ships one under that name has every selector
remapped back to SRG. Because the lane also relaxes the config to `required: false` and
`injectors.defaultRequire: 0` (one broken mixin must not take the pack down), such injections fail **silently**. The
translator therefore drops every root-level `*refmap.json` from the translated jar. The files are still read during
translation as descriptor hints (`Refmaps`), only the output copy is dropped.

## What this can do

- Move a **static** injector handler from a method that changed owner/class to a runtime hook at the equivalent point,
  and keep the accumulated state visible to the handlers that stayed in the mixin.
- Re-sign a handler for parameters added to a target (`M`), including converting a `CallbackInfoReturnable` for a target
  that became `void`, and rebuild old functional types (`bakeModels(BiFunction)` from `TextureGetter`).
- Rewrite `@At` call targets (`A`), and rewrite model-map keys/casts for `ModelResourceLocation` (`T` + `Mrl1201`).
- Retarget an inherited `@Shadow` member (field or method) to the superclass that declares it in 1.21.1. Mixin only
  searches the target class itself, so the shadow declaration is removed and the mixin's own references name the
  declaring superclass (a virtual call through it is the same call after the merge; a `super.` call meant that
  implementation anyway). A shadow 1.21.1 has nowhere is reported and the mixin is dropped instead of crashing.
- Report every drop: the degraded report (`logs/legacyconnector-degraded.txt`) names the mod and the count
  (the per-injection target detail and the solver's notes are in the run log); the layer's mixin audit counts
  applied/not-applied injectors of the layer itself.
- Be extended without touching a mod: add a row, a generic adapter, and — for a new hook type — a runtime caller.

## What this cannot do

- **Instance handlers.** `R` rows require `ACC_STATIC` and exactly the old captured parameters. A handler that uses the
  target's `this` or fields cannot be relocated; leave it in the mixin and share state (this is why the Sauce sprite
  accumulator's `@ModifyVariable` stayed a mixin while only `loadSprite` was relocated).
- **Change a caller's local variable.** A relocated handler receives the new pipeline's value and may replace it or
  accumulate state; it cannot rewrite another method's local the way `@ModifyVariable` does. That needs an in-place
  mixin that still targets the method.
- **Repair a callback-shape change against another mod's class.** `CallbackInfo` vs `CallbackInfoReturnable` depends on
  the runtime target's return type. For Minecraft/NeoForge classes the member index can prove it; for a native 1.21.1
  mod class the translator has no index, and Mixin rejects the handler at apply time (reported as a degraded mixin).
  Porting that mixin is the downstream mod's job.
- **Invent an equivalent hook point.** An `R` row without a runtime caller does nothing. A new hook type needs a
  reviewed call site in the 1.21.1 pipeline and thread-safety analysis (sprite loading runs on worker threads).
- **Revive a handler that Mixin itself drops** (missing shadow, bad accessor, invalid descriptor). Sharing state only
  connects handlers that are actually applied.
- **Carry behavior that the new type no longer has.** A `T` row is an adapter for the old *view*; it cannot restore
  removed members. The helper must be written and proven.
- **Cover a selector that is still SRG.** The translator maps SRG names it has tables for; a selector that remains SRG
  after translation has no runtime name to bind to, with or without a refmap.
- **Replace a mod port.** The layer translates Minecraft/Forge, not another mod's API: a 1.20.1 addon compiled against
  an older version of a target mod is the addon's porting problem.

## Debugging a silent mixin

1. Read `logs/legacyconnector-degraded.txt` (and the title-screen summary) first — translation drops and runtime
   `mixin not applied` events land there.
2. Start the client with `-Dmixin.debug.export=true` (a `jvmArgument` in the `client` run) and inspect
   `run/.mixin.out/class/...`: a handler named `localvar$...`/`handler$...` without a call at the injection point means
   Mixin merged it but the injector did not fire.
3. Inspect the translated cache jar (`run/.legacyconnector/cache/*.jar`) with `javap -v -p -c`: the config's `refmap`
   key must be gone, root `*refmap.json` files absent, relocated helpers public static, and the original mixin's
   remaining code reading the helper's fields.
4. `run` logs the solver's notes per translated jar; `tools/dev/check_mod_specific.py` (part of `./gradlew check`)
   rejects a mod name in the core. If a fix needs one, it belongs in a general row/helper instead.

Acceptance case (2026-12-09): native 1.21.1 Cookery/ChineseFood + JEI with Kaleidoscope Sauce 0.2.1 (1.20.1). The
relocated sprite handler filled 720 overlay sprites, and `SpriteLoader.stitch` for the blocks atlas received
2392 + 720 supplied sprites; no soup-base duplication and no `ModelResourceLocation` cast. The only remaining Sauce
loss there is `PickleJarSauceBucketMixin`'s `CallbackInfo` vs `CallbackInfoReturnable`, a target-mod shape change
covered by the limits above.
