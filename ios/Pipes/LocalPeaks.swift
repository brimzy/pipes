import AVFoundation
import CryptoKit

enum LocalPeaks {
    struct Analysis: Codable {
        let key: String
        let title: String
        let seconds: Double
        let peaks: [Float]
        let features: [Float]
    }
    static func read(_ url: URL, title: String) throws -> (peaks: [Float], match: String?) {
        let manager = FileManager.default
        let cache = manager.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("Audio52")
        try manager.createDirectory(at: cache, withIntermediateDirectories: true)
        let date = try url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate
        let key = SHA256.hash(data: Data("\(url.lastPathComponent)-\(date?.timeIntervalSince1970 ?? 0)".utf8))
            .map { String(format: "%02x", $0) }.joined()
        let target = cache.appendingPathComponent(key)
        func cached(_ path: URL) -> Analysis? {
            guard let bytes = try? Data(contentsOf: path),
                  let entry = try? PropertyListDecoder().decode(Analysis.self, from: bytes),
                  entry.features.count == 1200, entry.peaks.count == 64 else { return nil }
            return entry
        }
        let result: Analysis
        if let hit = cached(target) { result = hit }
        else {
            result = try analyze(url, title: title, key: key)
            try Task.checkCancellation()
            try? PropertyListEncoder().encode(result).write(to: target, options: .atomic)
        }
        if result.seconds >= 20 {
            let files = (try? manager.contentsOfDirectory(at: cache, includingPropertiesForKeys: nil)) ?? []
            for path in files where path != target {
                try Task.checkCancellation()
                guard let other = cached(path), abs(other.seconds - result.seconds) <= 2 else { continue }
                if pipes_similarity(result.features, other.features) > 0.86 { return (result.peaks, other.title) }
            }
        }
        return (result.peaks, nil)
    }

    private static func analyze(_ url: URL, title: String, key: String) throws -> Analysis {
        let file = try AVAudioFile(forReading: url, commonFormat: .pcmFormatInt16, interleaved: true)
        let channels = Int(file.processingFormat.channelCount)
        let rate = UInt32(file.processingFormat.sampleRate)
        let total = file.length
        guard total > 0, rate > 0, let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 8192)
            else { throw CocoaError(.fileReadCorruptFile) }
        var result = [Float](repeating: 0, count: 64)
        var features = [Float](repeating: 0, count: 1200)
        while file.framePosition < total {
            try Task.checkCancellation()
            let start = file.framePosition
            try file.read(into: buffer, frameCount: 8192)
            guard buffer.frameLength > 0, let pcm = buffer.int16ChannelData else { break }
            let count = Int(buffer.frameLength) * channels
            pipes_peaks(pcm[0], count, channels, UInt64(start), UInt64(total), &result, 64)
            if start < Int64(rate) * 60 {
                pipes_features(pcm[0], count, channels, UInt64(start), rate, &features)
            }
        }
        return Analysis(key: key, title: title, seconds: Double(total) / Double(rate), peaks: result, features: features)
    }
}
