/// When the screen is to be dark.
enum Screen {
    /// How long the Mac must be left alone before the screen goes dark again.
    static let waitingPause = 120.0, streamingPause = 30.0
    enum Want { case dark, bright, asItIs }

    /// - playedHere: a game that no phone plays is in front. Its player may hold a controller, which counts as no touch of the Mac.
    /// - alone: seconds since the Mac was last touched, or since such a game was in front.
    static func want(streaming: Bool, began: Bool, playedHere: Bool, allowed: Bool, alone: Double) -> Want {
        if playedHere || !allowed { return .bright }
        return began || alone > (streaming ? streamingPause : waitingPause) ? .dark : .asItIs
    }
}
