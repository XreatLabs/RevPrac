# RevPrac Documentation

This directory is the source of truth for RevPrac. `AGENTS.md` should stay short and point here instead of becoming a long manual.

## Start Here

- [PLAYING.md](PLAYING.md) covers server setup, commands and operator limits.
- `PRODUCT.md`: product vision, audience, feature direction, and current non-goals.
- [`ROADMAP.md`](../ROADMAP.md): implementation phases, dependency policy, and verification gates.
- `ARCHITECTURE.md`: planned domain boundaries and dependency direction.
- [VERIFICATION.md](VERIFICATION.md) records the live multiplayer, recovery and load results.
- `BUILDING.md`: local build, test, smoke, CI, and dependency update workflow.
- `HARNESS_ENGINEERING.md`: how this repository adopts agent-first harness engineering.
- `DECISIONS.md`: accepted project decisions and defaults.

## Documentation Rules

- Add or update docs when project behavior, architecture, setup, verification, or contributor workflow changes.
- Prefer concise pages with clear ownership over one large instruction file.
- Record important decisions in `DECISIONS.md` close to the work that introduced them.
- Keep docs verifiable. If a page describes a command or workflow, include the command that proves it still works.

## Current State

RevPrac supports solo duels, ranked and casual matchmaking, party fights and tournaments on Paper 1.21.11. Staff can configure arenas and kits, inspect operations, manage seasons and transfer player records.

SQLite and optional PostgreSQL persist global profiles, seasonal ratings, history and stats. JDBC recovery tables mirror the in-memory solo queue, matches and player snapshots. Physical partitioning remains conditional on measured database scale.
