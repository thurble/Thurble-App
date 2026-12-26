import SwiftUI
import AVFoundation

struct LayerView: View {
    let layer: Layer
    let time: Double
    var body: some View {
        let v = layer.value(at: time)
        let has = { (e: String) in layer.effects.contains(e) }
        let n = has("Tiles") ? 3 : 1
        return VStack {
            ForEach(0..<n, id: \.self) { _ in
                HStack { ForEach(0..<n, id: \.self) { _ in
                    if let shape = layer.shape { Image(systemName: shape).font(.system(size: 100)) } else { Text(layer.name) }
                } }
            }
        }
        .font(.system(size: 34, weight: .bold)).fixedSize()
        .foregroundColor(.mint1).padding(6)
        .hueRotation(.degrees(has("Hue") ? time * 90 : 0))
        .grayscale(has("Grayscale") ? 1 : 0)
        .brightness(has("Exposure") ? 0.3 : 0)
        .modifier(Invert(on: has("Invert")))
        .shadow(color: has("Glow") ? .mint1 : .clear, radius: 14)
        .shadow(color: has("Shadow") ? .black : .clear, radius: 3, x: 6, y: 6)
        .blur(radius: has("Blur") ? 4 : 0)
        .scaleEffect(v.scale * (has("Pulse") ? 1 + 0.15 * sin(time * 8) : 1))
        .rotationEffect(.degrees(v.rotation + (has("Spin") ? time * 120 : 0)))
        .opacity((time >= (layer.from ?? 0) && time <= (layer.to ?? .infinity) ? 1 : 0) * v.opacity * (has("Flash") && Int(time * 8) % 2 == 1 ? 0.2 : 1))
        .offset(x: has("Oscillate") ? sin(time * 8) * 20 : 0)
    }
}

struct Invert: ViewModifier {
    let on: Bool
    @ViewBuilder func body(content: Content) -> some View {
        if on { content.colorInvert() } else { content }
    }
}

struct Video: Identifiable { let id = UUID(); let url: URL }

struct ShareSheet: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: [url], applicationActivities: nil) }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

@available(iOS 16.0, *)
@MainActor func export(_ project: ThurbleProject) async throws -> URL {
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("thurble-\(UUID().uuidString).mp4")
    let writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
    let input = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: 720, AVVideoHeightKey: 1280])
    let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
        kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
        kCVPixelBufferWidthKey as String: 720, kCVPixelBufferHeightKey as String: 1280])
    writer.add(input)
    guard writer.startWriting() else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
    writer.startSession(atSourceTime: .zero)
    let photo = project.photo.flatMap { UIImage(data: $0) }
    for frame in 0..<Int(project.duration * 30) {
        let time = Double(frame) / 30
        let view = ZStack {
            Color.black
            if let photo { Image(uiImage: photo).resizable().scaledToFit() }
            ForEach(project.layers) { l in
                LayerView(layer: l, time: time).offset(x: l.value(at: time).x, y: l.value(at: time).y)
            }
        }.frame(width: 360, height: 640).clipped()
        let renderer = ImageRenderer(content: view)
        renderer.scale = 2
        while !input.isReadyForMoreMediaData {
            if writer.status == .failed { throw writer.error ?? CocoaError(.fileWriteUnknown) }
            try await Task.sleep(nanoseconds: 5_000_000)
        }
        var buffer: CVPixelBuffer?
        guard let image = renderer.cgImage, let pool = adaptor.pixelBufferPool,
              CVPixelBufferPoolCreatePixelBuffer(nil, pool, &buffer) == kCVReturnSuccess, let pixels = buffer else { throw CocoaError(.fileWriteUnknown) }
        CVPixelBufferLockBaseAddress(pixels, [])
        let context = CGContext(data: CVPixelBufferGetBaseAddress(pixels), width: 720, height: 1280, bitsPerComponent: 8,
                                bytesPerRow: CVPixelBufferGetBytesPerRow(pixels), space: CGColorSpaceCreateDeviceRGB(),
                                bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)
        context?.draw(image, in: CGRect(x: 0, y: 0, width: 720, height: 1280))
        CVPixelBufferUnlockBaseAddress(pixels, [])
        if !adaptor.append(pixels, withPresentationTime: CMTime(value: CMTimeValue(frame), timescale: 30)) {
            throw writer.error ?? CocoaError(.fileWriteUnknown)
        }
    }
    input.markAsFinished()
    writer.endSession(atSourceTime: CMTime(seconds: project.duration, preferredTimescale: 30))
    await writer.finishWriting()
    if writer.status != .completed { throw writer.error ?? CocoaError(.fileWriteUnknown) }
    return try await addAudio(url, project)
}

func addAudio(_ video: URL, _ project: ThurbleProject) async throws -> URL {
    guard let file = project.audioURL else { return video }
    let picture = AVURLAsset(url: video), music = AVURLAsset(url: file)
    let mix = AVMutableComposition()
    guard let source = try await picture.loadTracks(withMediaType: .video).first,
          let sound = try await music.loadTracks(withMediaType: .audio).first,
          let videoTrack = mix.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid),
          let audioTrack = mix.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid),
          let session = AVAssetExportSession(asset: mix, presetName: AVAssetExportPresetHighestQuality)
    else { throw CocoaError(.fileReadCorruptFile) }
    let length = CMTime(seconds: project.duration, preferredTimescale: 600)
    let audioLength = CMTimeMinimum(length, try await music.load(.duration))
    try videoTrack.insertTimeRange(CMTimeRange(start: .zero, duration: length), of: source, at: .zero)
    try audioTrack.insertTimeRange(CMTimeRange(start: .zero, duration: audioLength), of: sound, at: .zero)
    let level = Float(project.volume ?? 1)
    let fade = CMTime(seconds: min(project.fade ?? 0.5, audioLength.seconds / 2), preferredTimescale: 600)
    let input = AVMutableAudioMixInputParameters(track: audioTrack)
    if fade.seconds > 0 {
        input.setVolumeRamp(fromStartVolume: 0, toEndVolume: level, timeRange: CMTimeRange(start: .zero, duration: fade))
        input.setVolumeRamp(fromStartVolume: level, toEndVolume: 0, timeRange: CMTimeRange(start: CMTimeSubtract(audioLength, fade), duration: fade))
    } else { input.setVolume(level, at: .zero) }
    let audioMix = AVMutableAudioMix()
    audioMix.inputParameters = [input]
    let output = video.deletingPathExtension().appendingPathExtension("audio.mp4")
    session.audioMix = audioMix
    session.outputURL = output
    session.outputFileType = .mp4
    await session.export()
    if session.status != .completed { throw session.error ?? CocoaError(.fileWriteUnknown) }
    return output
}
