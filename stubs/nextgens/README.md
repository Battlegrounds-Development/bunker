# NextGens API stub (compile-only)

NextGens (by muhammaddaffa) is a premium plugin that isn't published to any public Maven repository, so CI can't download it. This directory holds a minimal, compile-only stub of the NextGens classes bunker uses, with signatures copied from the real API.

- Wired up in `build.gradle` as the `nextgensStub` source set, whose output is `compileOnly` for `main`.
- It's never packaged into the bunker jar. On the server, the real NextGens plugin (`depend: NextGens`) provides these classes.
- When bunker uses another NextGens method or type, add it here with the exact signature (return and parameter types matter for linking at runtime), or the plugin will fail with `NoSuchMethodError` on the server.
