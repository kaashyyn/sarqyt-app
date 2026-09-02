import SwiftUI

@main
struct SarqytPartnerApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                // Compose сам рисует под системными панелями и учитывает
                // safe area, поэтому SwiftUI-отступы здесь только мешают.
                .ignoresSafeArea(.all)
        }
    }
}
