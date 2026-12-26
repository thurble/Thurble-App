import SwiftUI

@main struct ThurbelApp: App {
    @StateObject private var store = Store()
    @State private var started = false
    var body: some Scene {
        WindowGroup {
            Group {
                if started { HomeView() } else { SplashView { started = true } }
            }
            .environmentObject(store).tint(.mint1).preferredColorScheme(.light)
        }
    }
}

struct SplashView: View {
    let start: () -> Void
    @State private var shown = false
    @State private var help = false
    var body: some View {
        ZStack {
            LinearGradient(colors: [.soft, .white, .soft], startPoint: .top, endPoint: .bottom).ignoresSafeArea()
            VStack(spacing: 10) {
                Spacer()
                Image("Logo").resizable().scaledToFit().frame(width: 190)
                    .scaleEffect(shown ? 1 : 0.6).shadow(color: .mint1.opacity(0.5), radius: shown ? 30 : 0)
                Text("thurble").font(.system(size: 34, weight: .bold))
                Text("Video & Motion Editor").font(.system(size: 14))
                Spacer()
                VStack(spacing: 12) {
                    Button(action: start) { Text("Mulai Buat Proyek").frame(maxWidth: .infinity) }.buttonStyle(Mint())
                    Button("Tutorial & Komunitas") { help = true }.frame(maxWidth: .infinity)
                }.glass()
                Text("by devnsepele").font(.caption)
            }.padding(24).foregroundColor(.ink)
        }
        .onAppear { withAnimation(.spring()) { shown = true } }
        .alert("Tutorial", isPresented: $help) { Button("Tutup", role: .cancel) {} } message: {
            Text("Buat proyek, geser layer, geser waktu, lalu tambah frame.")
        }
    }
}

struct HomeView: View {
    @EnvironmentObject var store: Store
    var body: some View {
        NavigationView {
            ZStack(alignment: .bottomTrailing) {
                Color.soft.ignoresSafeArea()
                ScrollView {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Proyek Anda").font(.headline)
                        if store.projects.isEmpty { Text("Belum ada proyek. Tekan + untuk membuat.").glass() }
                        ForEach($store.projects) { $p in
                            NavigationLink(destination: EditorView(project: $p)) {
                                HStack {
                                    Image("Logo").resizable().scaledToFit().frame(width: 48, height: 72)
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(p.name).bold()
                                        Text(p.date, style: .date).font(.caption)
                                        Text("9:16 | \(p.layers.count) layer | \(Int(p.duration)) detik").font(.caption)
                                    }
                                    Spacer()
                                }.glass()
                            }
                        }
                    }.padding().foregroundColor(.ink)
                }
                Button { store.add() } label: { Image(systemName: "plus") }.buttonStyle(Mint()).padding(24)
            }.navigationTitle("thurble")
        }.navigationViewStyle(.stack)
    }
}
