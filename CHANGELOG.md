# Changelog

## Unreleased

* Require the Murmures HUD and its two counters and life bar on entry. Report invalid
  exports through the retry screen. Reuse borrowed widgets until the HUD changes and
  pause outstanding transfers while their destinations are unavailable.

* Build the shared game, Desktop, Android and TeaVM launchers with Java 21.
  Desktop requires Java 21 or newer. The Android minimum remains API 21.

* **Breaking Web build change.** Retire the GWT launcher and `:html` tasks.
  Use [the TeaVM distribution](README.md#migrating-a-gwt-deployment).
  Keep the Java Box2D binary for the browser.
* Resolve the Runtime modules and shaders from Maven Local
  using the configured Runtime version.

* Add `:teavm:webDist` with shared assets, automatic WasmGC selection,
  a JavaScript fallback and explicit diagnostic URLs. Keep the standalone
  TeaVM targets.
* Use the Runtime Web module for standard asset reflection. Remove the
  game policy, its service registration and the nested prefab list.
