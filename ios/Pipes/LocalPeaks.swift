import AVFoundation

enum LocalPeaks {
    static func read(_ url: URL) throws -> [Float] {
        let file = try AVAudioFile(forReading: url, commonFormat: .pcmFormatInt16, interleaved: true)
        let channels = Int(file.processingFormat.channelCount)
        let total = file.length
        guard total > 0, let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 8192) else { return [] }
        var result = [Float](repeating: 0, count: 64)
        while file.framePosition < total {
            try Task.checkCancellation()
            let start = file.framePosition
            try file.read(into: buffer, frameCount: 8192)
            guard buffer.frameLength > 0, let pcm = buffer.int16ChannelData else { break }
            pipes_peaks(pcm[0], Int(buffer.frameLength) * channels, channels, UInt64(start), UInt64(total), &result, 64)
        }
        return result
    }
}
