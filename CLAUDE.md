@AGENTS.md

# bunker (BGSBunker)

Gives every player a private bunker: a slime world (Advanced Slime Paper) cloned from a template, with
NPCs (Citizens), holograms (DecentHolograms), generators (NextGens) and upgrade levels pasted in as
schematics (WorldEdit). Paper 1.21.8, Java 21, runs on top of BGSCore (`core-api`).

Build and test (GitHub Packages needs a token for core-api and the convention plugin):
```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export GITHUB_ACTOR=<github-user> GITHUB_TOKEN=$(gh auth token)
./gradlew build    # compile, JUnit/MockBukkit tests, Checkstyle, plugin.yml validation, jar
```

Knowledge files (read the relevant ones before changing code):
- `.claude/knowledge/architecture.md`: classes, services, bunkers.yml, world lifecycle, NPC/hologram ownership, threading
- `.claude/knowledge/decisions.md`: settled owner decisions for bunker (count integrity, no orphan NPCs, upgrades)
- `.claude/knowledge/gotchas.md`: known pitfalls with file:line
- `.claude/knowledge/conventions.md`: org-wide conventions (same in every repo)
