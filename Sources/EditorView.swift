import SwiftUI
import AVFoundation

struct EditorView: View {
    @Binding var project: ThurbleProject
    @State private var time = 0.0
    @State private var selected = 0
    @State private var playing = false
    @State private var effects = false
    @State private var curve = false
    @State private var picking = false
    @State private var dragStart: Keyframe?
    @State private var past: [[Layer]] = []
    @State private var future: [[Layer]] = []
    @State private var exporting = false
    @State private var tools = false
    @State private var player: AVAudioPlayer?
    @State private var video: Video?
    @State private var message: String?
    private let clock = Timer.publish(every: 1.0/30, on: .main, in: .common).autoconnect()

    var body: some View {
        VStack(spacing: 10) {
            GeometryReader { g in
                let s = g.size.width / 360
                ZStack {
                    backdrop
                    ForEach(Array(project.layers.enumerated()), id: \.element.id) { i, l in
                        LayerView(layer: l, time: time).border(i == selected ? Color.white : .clear)
                            .offset(offset(l)).gesture(drag(i, s))
                    }
                }.frame(width: 360, height: 640).clipped().scaleEffect(s)
                    .position(x: g.size.width / 2, y: g.size.height / 2)
            }.aspectRatio(9/16, contentMode: .fit)
            HStack(spacing: 22) {
                Button { undo() } label: { Image(systemName: "arrow.uturn.backward") }.disabled(past.isEmpty)
                Button { redo() } label: { Image(systemName: "arrow.uturn.forward") }.disabled(future.isEmpty)
                Button { record(); var c = project.layers[selected]; c.id = UUID(); project.layers.append(c); selected = project.layers.count - 1 } label: { Image(systemName: "plus.square.on.square") }
                Button { record(); project.layers.remove(at: selected); selected = 0 } label: { Image(systemName: "trash") }.disabled(project.layers.count < 2)
                Button { record(); playing = false; tools = true } label: { Image(systemName: "wand.and.stars") }
                Button { startExport() } label: { Image(systemName: "square.and.arrow.up") }.disabled(exporting)
            }
            TextField("Isi teks", text: Binding(get: { project.layers[min(selected, project.layers.count - 1)].name },
                                               set: { project.layers[selected].name = $0 })).textFieldStyle(.roundedBorder)
            if exporting { ProgressView("Mengekspor video...") }
            HStack(spacing: 24) {
                Button { time = 0 } label: { Image(systemName: "backward.end.fill") }
                Button { if time >= project.duration { time = 0 }; playing.toggle() } label: { Image(systemName: playing ? "pause.fill" : "play.fill") }
                Button { picking = true } label: { Image(systemName: "photo") }
                Button { record(); effects = true } label: { Image(systemName: "sparkles") }
                Button { record(); curve = true } label: { Image(systemName: "diamond") }
                Button { record(); project.layers.append(Layer(name: "Teks \(project.layers.count + 1)")); selected = project.layers.count - 1 } label: { Image(systemName: "plus.circle.fill") }
            }
            Slider(value: $time, in: 0...project.duration)
            Text(String(format: "%.2f detik", time)).font(.caption.monospacedDigit())
            ScrollView {
                ForEach(Array(project.layers.enumerated()), id: \.element.id) { i, l in
                    Button { selected = i } label: {
                        Text("\(l.name)  (\(l.keys.count) frame)").frame(maxWidth: .infinity, alignment: .leading).padding(8)
                            .background(Color.mint1.opacity(i == selected ? 0.8 : 0.3), in: RoundedRectangle(cornerRadius: 8))
                    }.foregroundColor(.ink)
                }
            }.frame(maxHeight: 130)
        }
        .padding().background(Color.soft.ignoresSafeArea())
        .navigationTitle(project.name).navigationBarTitleDisplayMode(.inline)
        .onReceive(clock) { _ in
            guard playing else { return }
            player?.volume = project.gain(at: time)
            time = min(project.duration, time + 1.0/30)
            if time >= project.duration { playing = false }
        }
        .onChange(of: playing) { on in
            player?.stop()
            guard on, let url = project.audioURL else { return }
            try? AVAudioSession.sharedInstance().setCategory(.playback)
            player = try? AVAudioPlayer(contentsOf: url)
            player?.currentTime = time
            player?.volume = project.gain(at: time)
            player?.play()
        }
        .onDisappear { playing = false; player?.stop() }
        .sheet(isPresented: $tools) { ToolsView(project: $project, selected: $selected) }
        .sheet(isPresented: $effects) { EffectsSheetView(active: $project.layers[selected].effects) }
        .sheet(isPresented: $curve) { KeyframeCurveView(layer: $project.layers[selected], time: time) }
        .sheet(item: $video) { ShareSheet(url: $0.url) }
        .alert("Export", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
            Button("Tutup", role: .cancel) {}
        } message: { Text(message ?? "") }
        .fileImporter(isPresented: $picking, allowedContentTypes: [.image]) { result in
            guard let url = try? result.get(), url.startAccessingSecurityScopedResource() else { return }
            defer { url.stopAccessingSecurityScopedResource() }
            project.photo = try? Data(contentsOf: url)
        }
    }

    @ViewBuilder private var backdrop: some View {
        Color.black
        if let d = project.photo, let img = UIImage(data: d) { Image(uiImage: img).resizable().scaledToFit() }
    }
    private func offset(_ l: Layer) -> CGSize { let v = l.value(at: time); return CGSize(width: v.x, height: v.y) }
    private func record() { past.append(project.layers); if past.count > 50 { past.removeFirst() }; future = [] }
    private func undo() { guard let l = past.popLast() else { return }; future.append(project.layers); selected = 0; project.layers = l }
    private func redo() { guard let l = future.popLast() else { return }; past.append(project.layers); selected = 0; project.layers = l }

    private func drag(_ i: Int, _ scale: CGFloat) -> some Gesture {
        DragGesture(coordinateSpace: .global).onChanged { d in
            selected = i
            if dragStart == nil { record(); dragStart = project.layers[i].value(at: time) }
            guard let s = dragStart else { return }
            var k = project.layers[i].keys.first { abs($0.t - time) < 0.05 } ?? project.layers[i].value(at: time)
            k.x = s.x + d.translation.width / scale; k.y = s.y + d.translation.height / scale
            if project.layers[i].keys.count == 1 { k.t = project.layers[i].keys[0].t }
            project.layers[i].set(k)
        }.onEnded { _ in dragStart = nil }
    }

    private func startExport() {
        guard #available(iOS 16.0, *) else { message = "Export butuh iOS 16 atau lebih baru."; return }
        playing = false; exporting = true
        let snapshot = project
        Task { @MainActor in
            do { video = Video(url: try await export(snapshot)) }
            catch { message = error.localizedDescription }
            exporting = false
        }
    }
}
