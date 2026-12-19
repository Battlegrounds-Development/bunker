# BGSBunker

[![CI](https://github.com/Battlegrounds-Development/bunker/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Battlegrounds-Development/bunker/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/Battlegrounds-Development/bunker?sort=semver&display_name=tag)](https://github.com/Battlegrounds-Development/bunker/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Battlegrounds-Development/bunker/total)](https://github.com/Battlegrounds-Development/bunker/releases)
![Paper](https://img.shields.io/badge/Paper-1.21.8-blue)
![Java](https://img.shields.io/badge/Java-21-orange)

Gives every player on the Battlegrounds server a private bunker: a pre-generated Advanced Slime Paper world with a schematic, Citizens NPCs, DecentHolograms holograms, NextGens generators and AxVaults storage. Running `/bunker` assigns a bunker the first time and teleports you to it.

## Download

**[⬇ Download the latest release](https://github.com/Battlegrounds-Development/bunker/releases/latest)**: grab `BGSBunker-<version>.jar` from the release's Assets.

- Release candidates (`-rc.N`) are listed on the [Releases page](https://github.com/Battlegrounds-Development/bunker/releases) as pre-releases.
- Every pull request's CI run also attaches a test jar; the link is in the PR's "BGS CI" comment.
- Release jars carry [build provenance](https://github.com/Battlegrounds-Development/bunker/attestations). Verify with `gh attestation verify <jar> -R Battlegrounds-Development/bunker`.

## Requirements

| | Version |
|---|---|
| Server | Paper 1.21.8 with [Advanced Slime Paper](https://github.com/InfernalSuite/AdvancedSlimePaper) (`ASPaperPlugin`) 4.1.0 |
| Java | 21 |
| [BGSCore](https://github.com/Battlegrounds-Development/core/releases/latest) | 1.0.0+ |
| WorldEdit / FastAsyncWorldEdit | 2.12.3+ (FAWE) |
| WorldGuard | 7.0.x |
| Citizens | 2.0.39+ |
| DecentHolograms | 2.9.7+ |
| AxVaults | 2.12.1+ |
| NextGens | 1.30+ |
| PlaceholderAPI (optional) | 2.12.2+ |

## Installation

1. Install the plugins listed under Requirements on an Advanced Slime Paper server.
2. Drop `BGSBunker-<version>.jar` into `plugins/` and restart the server.
3. Edit `plugins/BGSBunker/config.yml`: messages, `templateWorldName`, and the bunker templates (`main`, upgrade levels such as `farm`) with their schematics, NPCs, holograms and generators. Bunker ownership is stored in `bunkers.yml` (keyed by player UUID); don't edit it while the server is running.
4. Pre-create bunker worlds with `/bunkeradmin add <amount>` (this is heavy; run it when the server is quiet).

## Commands & permissions

| Command | Permission | Description |
|---|---|---|
| `/bunker` (`/b`), `/bunker home` | `bunker.use` (default: everyone) | Assigns you a bunker if you don't have one, then teleports you to it. |
| `/bunkeradmin add <amount>` (`/ba`) | `bunker.admin` (default: op) | Creates `<amount>` more bunker worlds. |
| `/bunkeradmin preview` | `bunker.admin` | Teleports you to the preview bunker built from `config.yml`. |
| `/bunkeradmin upgrade <level>` | `bunker.admin` | Applies an upgrade level to the preview bunker. |
| `/bunkeradmin playerupgrade <player> <level>` | `bunker.admin` | Grants an upgrade level to an online player's bunker. |
| `/bunkeradmin tp <player\|world> <name>` | `bunker.admin` | Teleports you to a player's bunker or to a bunker world. |
| `/bunkeradmin reload` | `bunker.admin` | Reloads `config.yml` and `bunkers.yml`. |
| `/bunkeradmin migrate <amount>` | `bunker.admin` | Not implemented yet. |
| | `bunker.upgrade` (default: everyone) | Reserved for player upgrades. |
| | `bunker.breakgen` (default: op) | Allows breaking NextGens generators; without it, breaking is cancelled. |

Both commands are also available under `/bgs` through BGSCore.

## Building from source

```bash
export GITHUB_TOKEN=$(gh auth token)   # GitHub Packages needs a token with read:packages, even for public packages
./gradlew build                        # jar in build/libs/
```

The build uses the shared [BGS Gradle conventions](https://github.com/Battlegrounds-Development/build-logic/blob/main/docs/gradle-conventions.md). NextGens is a premium plugin with no public Maven repository, so the build compiles against a small API stub in [`stubs/nextgens`](stubs/nextgens/README.md) that is never packaged into the jar.

## Releasing

Versions come only from git tags (SemVer). On `main`:

```bash
git tag v1.4.0 && git push origin v1.4.0        # or v1.4.0-rc.1 for a release candidate
```

CI builds, tests, attaches the jar to a GitHub Release, and attests its provenance.
