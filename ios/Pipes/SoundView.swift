import SwiftUI

enum SoundProfile {
    static let flat: [Float] = [0,0,0,0,0,0,0,0,0,0,0,1,0,0]
    static func read(_ name: String) -> [Float] {
        guard let values = UserDefaults.standard.array(forKey: name) as? [NSNumber], values.count == 14 else { return flat }
        return values.map(\.floatValue)
    }
}

struct SoundView: View {
    @State private var controls = SoundProfile.read("audio")
    @State private var slot = 1
    private var preset: String { "audioPreset-\(slot)" }
    @AppStorage("crossfade") private var fade = 0.0
    private let bands = ["31 Hz","63 Hz","125 Hz","250 Hz","500 Hz","1 kHz","2 kHz","4 kHz","8 kHz","16 kHz","Preamp"]
    var body: some View {
        Form {
            Section("Local and downloaded songs") {
                Toggle("Sound processing", isOn: flag(13))
                Text("Includes soft peak protection. Embedded videos use their own player.").font(.caption)
                Text(fade == 0 ? "Crossfade off" : "Crossfade · \(Int(fade)) seconds")
                Slider(value: $fade, in: 0...8, step: 1)
            }
            if controls[13] > 0 {
                Section("Sound") {
                    Toggle("Auto volume", isOn: flag(12))
                    Text("Stereo width · \(Int(controls[11] * 100))%")
                    Slider(value: $controls[11], in: 0...2, step: 0.05)
                    Button("Flat") { controls = SoundProfile.flat; controls[13] = 1 }
                    Button("Bass boost") { controls[0] = 5; controls[1] = 4; controls[2] = 2 }
                    Picker("Preset", selection: $slot) {
                        ForEach(1...3, id: \.self) { index in Text("Preset \(index)").tag(index) }
                    }
                    Button("Save custom preset") { UserDefaults.standard.set(controls, forKey: preset) }
                    Button("Recall preset") { controls = SoundProfile.read(preset); controls[13] = 1 }
                }
                Section("Equalizer") {
                    ForEach(bands.indices, id: \.self) { i in
                        VStack(alignment: .leading) {
                            Text("\(bands[i]) · \(Int(controls[i])) dB")
                            Slider(value: $controls[i], in: -12...12, step: 1)
                        }
                    }
                }
            }
        }.navigationTitle("Pipes Audio")
        .onChange(of: controls) { _, values in
            UserDefaults.standard.set(values, forKey: "audio")
            pipes_controls(values)
        }
    }
    private func flag(_ index: Int) -> Binding<Bool> {
        Binding(get: { controls[index] > 0 }, set: { controls[index] = $0 ? 1 : 0 })
    }
}
