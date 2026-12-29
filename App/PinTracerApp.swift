import SwiftUI

@main
struct PinTracerApp: App {
    @State private var model = AppModel()

    init() { Font.prepare() }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .preferredColorScheme(.dark)
                .tint(.cream)
                .environment(\.locale, Locale(identifier: "nl_NL"))
        }
    }
}

struct RootView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.scenePhase) private var phase

    /// GPS alleen als de app op het scherm staat en er een ronde loopt.
    private var needsLocation: Bool { phase == .active && model.isPlaying }

    var body: some View {
        Group {
            if model.isPlaying, let round = model.round {
                HoleScreen(round: round)
            } else {
                HomeScreen()
            }
        }
        .background(Color.forest)
        .onChange(of: needsLocation, initial: true) { _, needed in
            if needed { model.location.start() } else { model.location.stop() }
        }
        .task {
            while !Task.isCancelled {
                model.tick()
                try? await Task.sleep(for: .seconds(1))
            }
        }
    }
}
