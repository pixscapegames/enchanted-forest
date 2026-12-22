# Changelog

## Unreleased

* Resolve the Runtime modules, shaders and GWT sources from Maven Local
  using the configured Runtime version.

* Add `:teavm:webDist` with shared assets, automatic WasmGC selection,
  a JavaScript fallback and explicit diagnostic URLs. Keep the standalone
  targets and the GWT build.
* Use the Runtime Web module for standard asset reflection. Remove the
  game policy, its service registration and the nested prefab list.
