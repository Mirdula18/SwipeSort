import SwiftUI

/// A request from a button or the album picker: fly the top card off the same way a finger would.
struct CardCommand: Equatable {
    let id = UUID()
    let action: Action
}

/// The stack of photo cards. The top card follows the finger; the two behind it peek out.
/// Port of android/.../ui/swipe/CardStack.kt (numbers in ios/SHARED_CONSTANTS.md).
///
/// One touch handler does three jobs, so they can never fight:
/// - the finger moves more than 10 pt → it's a drag (touch-and-hold is cancelled);
/// - the finger stays still for 0.45 s → touch-and-hold (dragging is blocked until the finger lifts);
/// - the finger lifts quickly without moving → a tap.
struct CardStack: View {
    let cards: [MediaItem]
    let sizes: [String: Int64]
    let command: CardCommand?
    let haptics: Bool
    /// True while the album picker is open: the card is lifted and can't be dragged.
    let locked: Bool
    /// Touch-and-hold. nil = touch-and-hold does nothing.
    let onLongPress: (() -> Void)?
    let onTap: () -> Void
    /// Called after the top card has flown off the screen.
    let onSwiped: (Action) -> Void

    static let thresholdFraction: CGFloat = 0.30
    static let maxRotation: Double = 12
    static let holdSeconds: Double = 0.45
    static let holdSlop: CGFloat = 10
    static let flingVelocity: CGFloat = 1000

    @Environment(AppContainer.self) private var container
    @Environment(\.displayScale) private var displayScale

    @State private var offset: CGSize = .zero
    @State private var committing = false
    @State private var touchDown = false
    @State private var dragging = false
    @State private var pastThreshold = false
    @State private var holdFired = false
    @State private var holdTask: Task<Void, Never>?

    var body: some View {
        GeometryReader { geometry in
            let size = geometry.size
            let threshold = size.width * Self.thresholdFraction
            let visible = Array(cards.prefix(3).enumerated())

            ZStack {
                // Deepest card first, so the top card ends up in front.
                ForEach(visible.reversed(), id: \.element.id) { index, item in
                    SwipeCard(
                        item: item,
                        sizeBytes: sizes[item.id],
                        dragProgress: index == 0 && threshold > 0 ? offset.width / threshold : nil
                    )
                    .frame(width: size.width, height: size.height)
                    .modifier(CardPlacement(
                        index: index,
                        offset: offset,
                        size: size,
                        threshold: threshold,
                        lifted: locked
                    ))
                    .allowsHitTesting(false)
                }
            }
            .frame(width: size.width, height: size.height)
            .contentShape(Rectangle())
            .gesture(touchGesture(size: size, threshold: threshold))
            .accessibilityElement(children: .contain)
            .onChange(of: command) { _, new in
                if let new { flyOff(new.action, size: size) }
            }
            .onChange(of: cards.dropFirst().map(\.id), initial: true) { _, upcoming in
                // Pre-load the next cards' images at card size, so they appear instantly.
                let pixels = CGSize(width: size.width * displayScale, height: size.height * displayScale)
                container.images.startCaching(ids: upcoming, targetSize: pixels)
            }
        }
    }

    // MARK: - Touch

    private func touchGesture(size: CGSize, threshold: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .local)
            .onChanged { value in
                if !touchDown {
                    touchDown = true
                    holdFired = false
                    dragging = false
                    startHold()
                }
                let distance = hypot(value.translation.width, value.translation.height)
                if !dragging && distance > Self.holdSlop {
                    cancelHold()
                    if !holdFired && !locked && !committing { dragging = true }
                }
                guard dragging, !committing else { return }
                offset = value.translation
                let past = abs(offset.width) > threshold
                if past != pastThreshold {
                    pastThreshold = past
                    if past && haptics { Haptics.light() }
                }
            }
            .onEnded { value in
                touchDown = false
                cancelHold()
                pastThreshold = false
                if holdFired {
                    holdFired = false
                    return
                }
                if dragging {
                    dragging = false
                    guard !committing else { return }
                    let x = offset.width
                    let velocity = value.velocity.width
                    if x > threshold || (x > 0 && velocity > Self.flingVelocity) {
                        flyOff(.keep, size: size)
                    } else if x < -threshold || (x < 0 && velocity < -Self.flingVelocity) {
                        flyOff(.delete, size: size)
                    } else {
                        springBack()
                    }
                } else if !committing && !locked {
                    onTap()
                }
            }
    }

    private func startHold() {
        guard let onLongPress else { return }
        holdTask?.cancel()
        holdTask = Task {
            try? await Task.sleep(for: .seconds(Self.holdSeconds))
            guard !Task.isCancelled, touchDown, !dragging, !committing, !locked else { return }
            holdFired = true
            if haptics { Haptics.medium() }
            onLongPress()
        }
    }

    private func cancelHold() {
        holdTask?.cancel()
        holdTask = nil
    }

    // MARK: - Animations

    private func flyOff(_ action: Action, size: CGSize) {
        guard !committing, !cards.isEmpty else { return }
        committing = true
        if haptics { Haptics.medium() }
        let target: CGSize
        let duration: Double
        switch action {
        case .keep:
            target = CGSize(width: size.width * 1.6, height: offset.height)
            duration = 0.22
        case .delete:
            target = CGSize(width: -size.width * 1.6, height: offset.height)
            duration = 0.22
        case .move:
            target = CGSize(width: offset.width, height: -size.height * 1.4)
            duration = 0.26
        }
        withAnimation(.easeIn(duration: duration)) {
            offset = target
        } completion: {
            // The next card takes the top place without any animation.
            var transaction = Transaction()
            transaction.disablesAnimations = true
            withTransaction(transaction) {
                offset = .zero
                committing = false
                onSwiped(action)
            }
        }
    }

    private func springBack() {
        withAnimation(.spring(response: 0.31, dampingFraction: 0.75)) {
            offset = .zero
        }
    }
}

/// Where a card sits: the top card follows the finger; the ones behind move forward as it leaves.
private struct CardPlacement: ViewModifier {
    let index: Int
    let offset: CGSize
    let size: CGSize
    let threshold: CGFloat
    let lifted: Bool

    func body(content: Content) -> some View {
        if index == 0 {
            let rotation = size.width > 0
                ? min(CardStack.maxRotation, max(-CardStack.maxRotation, offset.width / size.width * CardStack.maxRotation))
                : 0
            content
                .scaleEffect(lifted ? 1.04 : 1)
                .animation(.spring(response: 0.31, dampingFraction: 1), value: lifted)
                .rotationEffect(.degrees(rotation))
                .offset(offset)
        } else {
            let away = max(
                abs(offset.width) / max(threshold, 1),
                abs(offset.height) / max(size.height * CardStack.thresholdFraction, 1)
            )
            let depth = CGFloat(index) - min(1, away)
            content
                .scaleEffect(1 - 0.05 * depth)
                .offset(y: 14 * depth)
        }
    }
}
