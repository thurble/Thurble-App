import SwiftUI

struct EffectsSheetView: View {
    @Binding var active: [String]
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    private let all = [("Tiles", "Mengulang layer", "square.grid.2x2"), ("Exposure", "Menaikkan kecerahan", "circle.lefthalf.filled"),
                       ("Blur", "Mengaburkan layer", "drop"), ("Oscillate", "Gerakan berirama", "waveform"), ("Glow", "Pendaran di tepi", "sun.max"),
                       ("Grayscale", "Hitam putih", "circle.righthalf.filled"), ("Invert", "Balik warna", "arrow.left.arrow.right"),
                       ("Hue", "Geser rona", "paintpalette"), ("Shadow", "Bayangan", "square.on.square"),
                       ("Spin", "Berputar terus", "arrow.clockwise"), ("Pulse", "Denyut ukuran", "heart"), ("Flash", "Berkedip", "bolt")]
    var body: some View {
        VStack {
            TextField("Cari Efek...", text: $query).textFieldStyle(.roundedBorder)
            ScrollView {
                ForEach(all.filter { query.isEmpty || $0.0.localizedCaseInsensitiveContains(query) }, id: \.0) { e in
                    Button {
                        if let i = active.firstIndex(of: e.0) { active.remove(at: i) } else { active.append(e.0) }
                    } label: {
                        HStack {
                            Image(systemName: e.2)
                            VStack(alignment: .leading) { Text(e.0).bold(); Text(e.1).font(.caption) }
                            Spacer()
                            if active.contains(e.0) { Image(systemName: "checkmark") }
                        }.glass()
                    }.foregroundColor(.ink)
                }
            }
            Button("Selesai") { dismiss() }.buttonStyle(Mint())
        }.padding().background(Color.soft.ignoresSafeArea())
    }
}

struct KeyframeCurveView: View {
    @Binding var layer: Layer
    let time: Double
    @Environment(\.dismiss) private var dismiss
    private let presets: [(String, [Double])] = [("Linear", [0,0,1,1]), ("Ease In", [0.42,0,1,1]), ("Ease Out", [0,0,0.58,1]),
                                                ("In-Out", [0.42,0,0.58,1]), ("Overshoot", [0.34,1.56,0.64,1])]
    private var index: Int { layer.keys.lastIndex { $0.t <= time + 0.05 } ?? 0 }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                Text("Edit kurva").font(.headline)
                HStack {
                    Button("Tambah Frame") { var k = layer.value(at: time); k.t = time; layer.set(k) }
                    Button("Hapus Frame") { if layer.keys.count > 1 { layer.keys.remove(at: index) } }
                }.buttonStyle(Mint())
                graph.frame(width: 260, height: 260).padding(30).glass()
                ScrollView(.horizontal) {
                    HStack {
                        ForEach(presets, id: \.0) { p in
                            Button(p.0) {
                                let v = p.1
                                layer.keys[index].c1x = v[0]; layer.keys[index].c1y = v[1]
                                layer.keys[index].c2x = v[2]; layer.keys[index].c2y = v[3]
                            }.buttonStyle(.bordered)
                        }
                    }
                }
                slider("Skala", \.scale, 0.1...4)
                slider("Putar", \.rotation, -360...360)
                slider("Opasitas", \.opacity, 0...1)
                Button("Selesai") { dismiss() }
            }.padding()
        }.background(Color.soft.ignoresSafeArea())
    }

    private func slider(_ name: String, _ path: WritableKeyPath<Keyframe, Double>, _ range: ClosedRange<Double>) -> some View {
        HStack {
            Text(name).frame(width: 80, alignment: .leading)
            Slider(value: Binding(get: { layer.keys[index][keyPath: path] }, set: { layer.keys[index][keyPath: path] = $0 }), in: range)
        }
    }

    private var graph: some View {
        let k = layer.keys[index]
        let p1 = CGPoint(x: k.c1x * 260, y: (1 - k.c1y) * 260), p2 = CGPoint(x: k.c2x * 260, y: (1 - k.c2y) * 260)
        let a = CGPoint(x: 0, y: 260), b = CGPoint(x: 260, y: 0)
        return ZStack {
            Path { $0.move(to: a); $0.addLine(to: p1); $0.move(to: b); $0.addLine(to: p2) }.stroke(.gray)
            Path { $0.move(to: a); $0.addCurve(to: b, control1: p1, control2: p2) }.stroke(Color.mint1, lineWidth: 3)
            handle(p1, \.c1x, \.c1y)
            handle(p2, \.c2x, \.c2y)
        }.coordinateSpace(name: "graph")
    }

    private func handle(_ p: CGPoint, _ x: WritableKeyPath<Keyframe, Double>, _ y: WritableKeyPath<Keyframe, Double>) -> some View {
        Circle().fill(Color.mint1).frame(width: 26, height: 26).position(p)
            .gesture(DragGesture(coordinateSpace: .named("graph")).onChanged { d in
                layer.keys[index][keyPath: x] = min(max(d.location.x / 260, 0), 1)
                layer.keys[index][keyPath: y] = 1 - d.location.y / 260
            })
    }
}
