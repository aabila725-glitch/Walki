import SwiftUI

@main
struct WalkieNetApp: App {
    @StateObject private var runtime = WalkieRadioRuntime.shared
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            WalkieScreen(runtime: runtime)
                .onAppear {
                    runtime.ensureStarted()
                }
                .onChange(of: scenePhase) { newPhase in
                    runtime.handleScenePhaseChanged(newPhase)
                }
        }
    }
}
