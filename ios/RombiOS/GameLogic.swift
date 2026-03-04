import Foundation
import SwiftUI

enum Player: String, CaseIterable, Codable {
    case p1 = "X"
    case p2 = "O"

    var label: String { rawValue }
    var lineColor: Color {
        switch self {
        case .p1: return Color(red: 0.39, green: 0.56, blue: 0.97) // IndigoSecondary-ish
        case .p2: return Color(red: 0.34, green: 0.42, blue: 0.84) // IndigoPrimary-ish
        }
    }

    func other() -> Player { self == .p1 ? .p2 : .p1 }
}

enum GameMode: String, CaseIterable, Codable { case pvp, vsAI }

struct NodeId: Hashable, Comparable, Codable {
    let r: Int
    let c: Int
    static func < (lhs: NodeId, rhs: NodeId) -> Bool {
        if lhs.r == rhs.r { return lhs.c < rhs.c }
        return lhs.r < rhs.r
    }
}

struct EdgeKey: Hashable, Codable {
    let a: NodeId
    let b: NodeId
    init(_ a: NodeId, _ b: NodeId) {
        if a < b { self.a = a; self.b = b } else { self.a = b; self.b = a }
    }
}

struct CellState: Identifiable, Codable {
    let id: Int
    let row: Int
    let col: Int
    let edges: [EdgeKey]
    var owner: Player?
}

struct GameState: Codable, Equatable {
    let size: Int
    let mode: GameMode
    var cells: [CellState]
    var edgeOwners: [EdgeKey: Player?]
    let edgeToCells: [EdgeKey: [Int]]
    var current: Player = .p1
    var scores: [Player: Int] = [.p1: 0, .p2: 0]
    var finished: Bool = false
}

// MARK: - Colors
let DeepBackground = Color(red: 0.05, green: 0.07, blue: 0.14)
let LineEmpty = Color.white.opacity(0.3)
let CellFill = Color(red: 0.11, green: 0.16, blue: 0.27)

// MARK: - Core Logic
func buildInitialState(size: Int, mode: GameMode) -> GameState {
    let grid = 2 * size - 1
    var cells: [CellState] = []
    var edgeOwners: [EdgeKey: Player?] = [:]
    var edgeToCells: [EdgeKey: [Int]] = [:]

    func addEdge(_ a: NodeId, _ b: NodeId, cellIndex: Int) {
        let key = EdgeKey(a, b)
        if edgeOwners[key] == nil { edgeOwners[key] = nil }
        edgeToCells[key, default: []].append(cellIndex)
    }

    func isValidCell(_ r: Int, _ c: Int) -> Bool {
        let center = size - 1
        return abs(r - center) + abs(c - center) < size
    }

    var idx = 0
    for r in 0..<grid {
        for c in 0..<grid {
            if !isValidCell(r, c) { continue }
            let tl = NodeId(r: r, c: c)
            let tr = NodeId(r: r, c: c + 1)
            let bl = NodeId(r: r + 1, c: c)
            let br = NodeId(r: r + 1, c: c + 1)

            let edges = [EdgeKey(tl, tr), EdgeKey(bl, br), EdgeKey(tl, bl), EdgeKey(tr, br)]
            edges.forEach { addEdge($0.a, $0.b, cellIndex: idx) }
            cells.append(CellState(id: idx, row: r, col: c, edges: edges, owner: nil))
            idx += 1
        }
    }

    return GameState(size: size, mode: mode, cells: cells, edgeOwners: edgeOwners, edgeToCells: edgeToCells, current: .p1, scores: [.p1: 0, .p2: 0], finished: false)
}

func playEdge(_ state: GameState, edge: EdgeKey) -> GameState {
    guard state.edgeOwners[edge] == nil, !state.finished else { return state }
    var newEdges = state.edgeOwners
    newEdges[edge] = state.current
    var newCells = state.cells
    var newScores = state.scores
    var captured = 0

    if let cellIdxs = state.edgeToCells[edge] {
        for idx in cellIdxs {
            let cell = newCells[idx]
            let closed = cell.edges.allSatisfy { newEdges[$0] != nil }
            if closed && cell.owner == nil {
                newCells[idx].owner = state.current
                newScores[state.current, default: 0] += 1
                captured += 1
            }
        }
    }

    let remaining = newEdges.values.filter { $0 == nil }.count
    let finished = remaining == 0
    let nextPlayer = (captured > 0 && !finished) ? state.current : state.current.other()

    return GameState(
        size: state.size,
        mode: state.mode,
        cells: newCells,
        edgeOwners: newEdges,
        edgeToCells: state.edgeToCells,
        current: nextPlayer,
        scores: newScores,
        finished: finished
    )
}

func chooseAiMove(_ state: GameState) -> EdgeKey? {
    let available = state.edgeOwners.filter { $0.value == nil }.map { $0.key }
    guard !available.isEmpty else { return nil }

    func edgesOwnedCount(cell: CellState, edgeOverride: EdgeKey? = nil) -> Int {
        cell.edges.filter { e in state.edgeOwners[e] != nil || e == edgeOverride }.count
    }

    let scored: [(EdgeKey, Int)] = available.map { edge in
        let cells = state.edgeToCells[edge] ?? []
        let captureCount = cells.filter { idx in
            let cell = state.cells[idx]
            cell.owner == nil && edgesOwnedCount(cell: cell, edgeOverride: edge) == cell.edges.count
        }.count
        let riskyOpenCount = cells.filter { idx in
            let cell = state.cells[idx]
            cell.owner == nil && edgesOwnedCount(cell: cell, edgeOverride: edge) == cell.edges.count - 1
        }.count
        let score = captureCount * 100 - riskyOpenCount * 15 + (5 - cells.count)
        return (edge, score)
    }

    let bestScore = scored.map { $0.1 }.max() ?? 0
    let best = scored.filter { $0.1 == bestScore }.map { $0.0 }
    return best.randomElement()
}

// MARK: - Geometry
struct BoardGeometry {
    let nodePositions: [NodeId: CGPoint]
    let edgeSegments: [EdgeKey: (CGPoint, CGPoint)]
    let cellRects: [Int: CGRect]
    let step: CGFloat
}

func buildGeometry(state: GameState, side: CGFloat, padding: CGFloat) -> BoardGeometry {
    let grid = 2 * state.size - 1
    let pad = padding
    let step = (side - pad * 2) / CGFloat(grid)

    var nodePositions: [NodeId: CGPoint] = [:]
    for r in 0...grid {
        for c in 0...grid {
            nodePositions[NodeId(r: r, c: c)] = CGPoint(x: pad + CGFloat(c) * step, y: pad + CGFloat(r) * step)
        }
    }

    var cellRects: [Int: CGRect] = [:]
    for cell in state.cells {
        if let topLeft = nodePositions[NodeId(r: cell.row, c: cell.col)] {
            let rect = CGRect(origin: topLeft, size: CGSize(width: step, height: step))
            cellRects[cell.id] = rect
        }
    }

    var edgeSegments: [EdgeKey: (CGPoint, CGPoint)] = [:]
    for (edge, _) in state.edgeOwners {
        if let start = nodePositions[edge.a], let end = nodePositions[edge.b] {
            edgeSegments[edge] = (start, end)
        }
    }

    return BoardGeometry(nodePositions: nodePositions, edgeSegments: edgeSegments, cellRects: cellRects, step: step)
}

func findEdgeHit(point: CGPoint, geometry: BoardGeometry) -> EdgeKey? {
    let threshold = geometry.step * 0.5
    var best: (EdgeKey, CGFloat)? = nil
    for (edge, segment) in geometry.edgeSegments {
        let d = distanceToSegment(p: point, a: segment.0, b: segment.1)
        if d < threshold {
            if let current = best {
                if d < current.1 { best = (edge, d) }
            } else {
                best = (edge, d)
            }
        }
    }
    return best?.0
}

private func distanceToSegment(p: CGPoint, a: CGPoint, b: CGPoint) -> CGFloat {
    let ab = CGPoint(x: b.x - a.x, y: b.y - a.y)
    let ap = CGPoint(x: p.x - a.x, y: p.y - a.y)
    let abLen2 = ab.x * ab.x + ab.y * ab.y
    if abLen2 == 0 { return hypot(ap.x, ap.y) }
    let t = max(0, min(1, (ap.x * ab.x + ap.y * ab.y) / abLen2))
    let proj = CGPoint(x: a.x + ab.x * t, y: a.y + ab.y * t)
    return hypot(p.x - proj.x, p.y - proj.y)
}
