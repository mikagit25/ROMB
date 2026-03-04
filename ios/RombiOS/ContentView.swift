import SwiftUI

struct ContentView: View {
    @State private var boardSize: Int = 4
    @State private var mode: GameMode = .pvp
    @State private var gameState: GameState = buildInitialState(size: 4, mode: .pvp)
    @State private var showRules = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                header
                BoardView(gameState: gameState) { edge in
                    handleEdgeTap(edge)
                }
                footer
            }
            .padding(16)
        }
        .background(DeepBackground.ignoresSafeArea())
        .preferredColorScheme(.dark)
        .onChange(of: boardSize) { _ in resetGame() }
        .onChange(of: mode) { _ in resetGame() }
        .onChange(of: gameState.current) { _ in handleAiTurnIfNeeded() }
        .onChange(of: gameState.finished) { _ in handleAiTurnIfNeeded() }
        .sheet(isPresented: $showRules) {
            RulesSheet()
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("ROMB")
                    .font(.title2.bold())
                    .foregroundColor(.white)
                Spacer()
                Button("Rules") { showRules = true }
                    .foregroundColor(.white.opacity(0.9))
            }

            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading) {
                    Text("Board size: \(boardSize)")
                        .foregroundColor(.white)
                    Slider(value: Binding(get: {
                        Double(boardSize)
                    }, set: { newVal in
                        boardSize = Int(newVal.rounded()).clamped(to: 3...7)
                    }), in: 3...7, step: 1)
                        .accentColor(Player.p1.lineColor)
                }
                Button(action: { resetGame() }) {
                    Image(systemName: "arrow.clockwise")
                        .foregroundColor(.white)
                        .padding(10)
                        .background(Circle().fill(LineEmpty))
                }
            }

            Picker("Mode", selection: $mode) {
                Text("PvP").tag(GameMode.pvp)
                Text("Vs AI").tag(GameMode.vsAI)
            }
            .pickerStyle(.segmented)

            Button(action: { resetGame() }) {
                Text("Start Game")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .tint(Player.p2.lineColor)

            HStack(spacing: 10) {
                Badge(text: "Turn: \(gameState.current.label)", color: gameState.current.lineColor)
                Badge(text: "Score X: \(gameState.scores[.p1] ?? 0) | O: \(gameState.scores[.p2] ?? 0)", color: LineEmpty)
                if gameState.finished {
                    let p1 = gameState.scores[.p1] ?? 0
                    let p2 = gameState.scores[.p2] ?? 0
                    let winner: String = p1 > p2 ? "X wins" : (p2 > p1 ? "O wins" : "Draw")
                    Badge(text: winner, color: Player.p1.lineColor.opacity(0.7))
                }
            }
        }
    }

    private var footer: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Goal: close cells by drawing the fourth edge; captured cells add to your score.")
                .foregroundColor(.white.opacity(0.8))
                .font(.footnote)
            Text("Tap edges to claim them. Capturing a cell grants an extra turn. In Vs AI, O moves automatically.")
                .foregroundColor(.white.opacity(0.7))
                .font(.footnote)
        }
    }

    private func resetGame() {
        gameState = buildInitialState(size: boardSize, mode: mode)
    }

    private func handleEdgeTap(_ edge: EdgeKey) {
        guard gameState.edgeOwners[edge] == nil, !gameState.finished else { return }
        if mode == .vsAI && gameState.current == .p2 { return }

        let beforeScore = gameState.scores[gameState.current] ?? 0
        let next = playEdge(gameState, edge: edge)
        let afterScore = next.scores[gameState.current] ?? beforeScore
        if afterScore > beforeScore {
            UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
        } else {
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        }
        gameState = next
    }

    private func handleAiTurnIfNeeded() {
        guard mode == .vsAI, gameState.current == .p2, !gameState.finished else { return }
        Task { await performAiTurn() }
    }

    @MainActor
    private func performAiTurn() async {
        try? await Task.sleep(nanoseconds: 220_000_000)
        var next = gameState
        while mode == .vsAI && next.current == .p2 && !next.finished {
            guard let move = chooseAiMove(next) else { break }
            next = playEdge(next, edge: move)
            gameState = next
            if next.current == .p2 && !next.finished {
                try? await Task.sleep(nanoseconds: 170_000_000)
            }
        }
    }
}

struct BoardView: View {
    let gameState: GameState
    let onEdgeTap: (EdgeKey) -> Void

    var body: some View {
        GeometryReader { proxy in
            let side = min(proxy.size.width, max(proxy.size.height, proxy.size.width))
            let geometry = buildGeometry(state: gameState, side: side, padding: 18)

            Canvas { context, size in
                for (idx, rect) in geometry.cellRects {
                    let cell = gameState.cells[idx]
                    let fillAlpha: CGFloat = cell.owner == nil ? 0.9 : 0.95
                    context.fill(Path(rect), with: .color(CellFill.opacity(fillAlpha)))

                    if let owner = cell.owner {
                        var text = Text(owner.label).font(.system(size: geometry.step * 0.6, weight: .bold))
                        context.draw(text, at: CGPoint(x: rect.midX, y: rect.midY))
                    }
                }

                for (edge, segment) in geometry.edgeSegments {
                    let owner = gameState.edgeOwners[edge] ?? nil
                    let strokeColor: Color = {
                        switch owner {
                        case .some(.p1): return Player.p1.lineColor
                        case .some(.p2): return Player.p2.lineColor
                        case .none: return LineEmpty
                        }
                    }()
                    var path = Path()
                    path.move(to: segment.0)
                    path.addLine(to: segment.1)
                    let width = (owner == nil ? geometry.step * 0.12 : geometry.step * 0.16)
                    context.stroke(path, with: .color(strokeColor), lineWidth: width, lineCap: .round)
                }

                for (_, point) in geometry.nodePositions {
                    context.fill(Path(ellipseIn: CGRect(x: point.x - geometry.step * 0.08, y: point.y - geometry.step * 0.08, width: geometry.step * 0.16, height: geometry.step * 0.16)), with: .color(Color.white.opacity(0.2)))
                }
            }
            .frame(height: side)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0).onEnded { value in
                if let hit = findEdgeHit(point: value.location, geometry: geometry) {
                    onEdgeTap(hit)
                }
            })
        }
        .frame(minHeight: 360)
    }
}

struct Badge: View {
    let text: String
    let color: Color
    var body: some View {
        Text(text)
            .font(.caption.bold())
            .padding(.vertical, 6)
            .padding(.horizontal, 12)
            .background(Capsule().fill(color))
            .foregroundColor(.white)
    }
}

struct RulesSheet: View {
    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 12) {
                Text("Rules")
                    .font(.title2.bold())
                Text("Players take turns drawing edges. Closing a cell captures it and grants an extra turn. Highest score wins when the board is full.")
                Text("Tip: avoid giving the opponent easy closes; try to force them to open chains of nearly complete cells.")
                Spacer()
            }
            .padding()
            .navigationTitle("ROMB")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }

    @Environment(\.dismiss) private var dismiss
}

private extension Int {
    func clamped(to range: ClosedRange<Int>) -> Int {
        min(max(self, range.lowerBound), range.upperBound)
    }
}

#Preview {
    ContentView()
}
