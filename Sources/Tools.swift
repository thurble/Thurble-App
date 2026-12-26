import SwiftUI

struct ToolsView: View {
    @Binding var project: ThurbleProject
    @Binding var selected: Int
    @Environment(\.dismiss) private var dismiss
    @State private var picking = false
    @State private var error: String?
    private var i: Int { min(selected, project.layers.count - 1) }

    var body: some View {
        NavigationView {
            Form {
                Section(header: Text("Animasi masuk (mengganti frame layer)")) {
                    ForEach(["Fade", "Zoom", "Geser", "Putar", "Pop"], id: \.self) { name in
                        Button(name) { animate(name); dismiss() }
                    }
                }
                Section(header: Text("Tambah bentuk")) {
                    ForEach([("Kotak", "square.fill"), ("Bulat", "circle.fill"), ("Bintang", "star.fill"), ("Hati", "heart.fill")], id: \.0) { s in
                        Button(s.0) {
                            project.layers.append(Layer(name: s.0, shape: s.1))
                            selected = project.layers.count - 1
                            dismiss()
                        }
                    }
                }
                Section(header: Text("Waktu")) {
                    Stepper("Durasi video: \(Int(project.duration)) detik", value: $project.duration, in: 1...60, step: 1)
                    slider("Layer mulai", Binding(get: { project.layers[i].from ?? 0 }, set: { project.layers[i].from = $0 }), 0...project.duration)
                    slider("Layer selesai", Binding(get: { min(project.layers[i].to ?? project.duration, project.duration) }, set: { project.layers[i].to = $0 }), 0...project.duration)
                }
                Section(header: Text("Musik")) {
                    Button(project.audio == nil ? "Pilih musik" : "Ganti musik") { picking = true }
                    if project.audio != nil {
                        slider("Volume", Binding(get: { project.volume ?? 1 }, set: { project.volume = $0 }), 0...1)
                        slider("Fade", Binding(get: { project.fade ?? 0.5 }, set: { project.fade = $0 }), 0...3)
                        Button("Hapus musik", role: .destructive) { project.audio = nil }
                    }
                    if let error { Text(error).foregroundColor(.red) }
                }
            }
            .navigationTitle("Alat motion")
            .toolbar { Button("Selesai") { dismiss() } }
            .fileImporter(isPresented: $picking, allowedContentTypes: [.audio]) { result in
                do {
                    let source = try result.get()
                    let access = source.startAccessingSecurityScopedResource()
                    defer { if access { source.stopAccessingSecurityScopedResource() } }
                    let name = UUID().uuidString + "." + source.pathExtension
                    let folder = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
                    try FileManager.default.copyItem(at: source, to: folder.appendingPathComponent(name))
                    project.audio = name
                    error = nil
                } catch { self.error = "Musik gagal dibuka: \(error.localizedDescription)" }
            }
        }
    }

    private func slider(_ name: String, _ value: Binding<Double>, _ range: ClosedRange<Double>) -> some View {
        HStack {
            Text("\(name) \(value.wrappedValue, specifier: "%.1f")").frame(width: 130, alignment: .leading)
            Slider(value: value, in: range)
        }
    }

    private func animate(_ name: String) {
        let start = project.layers[i].from ?? 0
        var end = project.layers[i].value(at: start + 0.8)
        end.t = start + 0.8
        var first = end
        first.t = start
        switch name {
        case "Fade": first.opacity = 0
        case "Zoom": first.scale = 0.1
        case "Geser": first.x = end.x - 360
        case "Putar": first.rotation = end.rotation - 360; first.scale = 0.1
        default:
            first.scale = 0.1
            end.c1x = 0.34; end.c1y = 1.56; end.c2x = 0.64; end.c2y = 1
        }
        project.layers[i].keys = [first, end]
    }
}
