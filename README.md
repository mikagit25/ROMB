# Romb — Lines and Cells (Android)

Android game inspired by dots-and-boxes on a diamond grid. Two players (or player vs AI) draw colored lines to close cells. Closed cells are claimed with X/O; each capture grants an extra move. Winner has more claimed cells when all edges are drawn.

## Features
- Diamond board with adjustable width `N` (3–7), rendered with Jetpack Compose Canvas.
- Two modes: pass-and-play and vs AI (simple strategy: capture if possible, otherwise avoid gifting closures when it can).
- Visual polish: gradient background, colored lines per player, soft node dots, captured cells marked with X/O.
- Live score, current turn badge, and end-of-game result (win/draw).
- Responsive board: scales to screen; tap edges to draw.

## How to Play
1. Pick size with the slider and mode (2 players or vs AI), then tap refresh to start if needed.
2. Tap a free edge to draw your line. If you close a cell, it is marked with your symbol and you move again.
3. Play continues until all edges are filled. The higher cell count wins; equal counts mean a draw.

## Controls
- **Edge tap:** place a line (only on free edges).
- **Refresh button:** restart with current size/mode.
- **Mode toggle:** switch between PVP and vs AI; restarts the game.

## Build & Run
- Open the project in Android Studio (Giraffe or newer) with Android Gradle Plugin 8+.
- Sync Gradle, then Run on an emulator or device (API 24+ recommended).
- CLI: `./gradlew assembleDebug` to build, `./gradlew installDebug` to deploy to a connected device.

## Implementation Notes
- UI: Jetpack Compose (Material 3) with a custom Canvas for geometry.
- Logic: board modeled with nodes, edges, and cells; edge-to-cell mapping for fast closure checks; extra turns on capture.
- AI: greedy capture > safe move (avoids creating 3-sided cells when possible) > random fallback.

## Roadmap Ideas
- Stronger AI (minimax/heuristics), undo/redo, move hints.
- Animations for captures, haptics, and sound effects.
- Online play or stats persistence.
