import SwiftUI

extension Color {
    static let mint1 = Color(red: 0.204, green: 0.820, blue: 0.702)
    static let ink = Color(red: 0.118, green: 0.118, blue: 0.180)
    static let soft = Color(red: 0.918, green: 0.969, blue: 0.957)
}
extension View {
    func glass() -> some View {
        padding(14).background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
            .shadow(color: .black.opacity(0.08), radius: 10, y: 4)
    }
}
struct Mint: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.headline).foregroundColor(.white).padding(.vertical, 12).padding(.horizontal, 20)
            .background(Color.mint1.opacity(configuration.isPressed ? 0.7 : 1), in: RoundedRectangle(cornerRadius: 14))
    }
}

struct Keyframe: Codable, Equatable {
    var t: Double
    var x = 0.0, y = 0.0, scale = 1.0, rotation = 0.0, opacity = 1.0
    var c1x = 0.42, c1y = 0.0, c2x = 0.58, c2y = 1.0   // kurva menuju keyframe ini
}

func ease(_ p: Double, _ k: Keyframe) -> Double {
    func b(_ s: Double, _ a: Double, _ c: Double) -> Double { 3*(1-s)*(1-s)*s*a + 3*(1-s)*s*s*c + s*s*s }
    var lo = 0.0, hi = 1.0
    for _ in 0..<30 { let m = (lo+hi)/2; if b(m, k.c1x, k.c2x) < p { lo = m } else { hi = m } }
    return b(lo, k.c1y, k.c2y)
}

struct Layer: Codable, Identifiable {
    var id = UUID()
    var name: String
    var keys = [Keyframe(t: 0)]
    var effects: [String] = []
    var shape: String?
    var from: Double?
    var to: Double?
    func value(at t: Double) -> Keyframe {
        guard let next = keys.firstIndex(where: { $0.t >= t }) else { return keys.last ?? Keyframe(t: t) }
        if next == 0 { return keys[0] }
        let a = keys[next-1], b = keys[next], q = ease((t - a.t) / (b.t - a.t), b)
        func mix(_ u: Double, _ v: Double) -> Double { u + (v-u)*q }
        return Keyframe(t: t, x: mix(a.x,b.x), y: mix(a.y,b.y), scale: mix(a.scale,b.scale),
                        rotation: mix(a.rotation,b.rotation), opacity: mix(a.opacity,b.opacity))
    }
    mutating func set(_ k: Keyframe) {
        if let i = keys.firstIndex(where: { abs($0.t - k.t) < 0.05 }) { keys[i] = k }
        else { keys.append(k); keys.sort { $0.t < $1.t } }
    }
}

struct ThurbleProject: Codable, Identifiable {
    var id = UUID()
    var name: String
    var date = Date()
    var duration = 5.0
    var photo: Data?
    var audio: String?
    var volume: Double?
    var fade: Double?
    var audioURL: URL? { audio.map { FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent($0) } }
    func gain(at t: Double) -> Float {
        let f = fade ?? 0.5
        let edge = f > 0 ? max(0, min(1, t / f, (duration - t) / f)) : 1
        return Float((volume ?? 1) * edge)
    }
    var layers: [Layer] = [Layer(name: "thurble")]
}

final class Store: ObservableObject {
    private let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("projects.json")
    @Published var projects: [ThurbleProject] = [] { didSet { try? JSONEncoder().encode(projects).write(to: url, options: .atomic) } }
    init() {
        if let d = try? Data(contentsOf: url), let p = try? JSONDecoder().decode([ThurbleProject].self, from: d) { projects = p }
    }
    func add() { projects.insert(ThurbleProject(name: "Proyek Baru \(projects.count + 1)"), at: 0) }
}
