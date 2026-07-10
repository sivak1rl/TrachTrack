import Foundation

// Time formatting helpers, mirroring android/.../ui/screens/Util.kt.

private let timeFormatter: DateFormatter = {
    let f = DateFormatter()
    f.dateFormat = "h:mm a"
    return f
}()

private let dateTimeFormatter: DateFormatter = {
    let f = DateFormatter()
    f.dateFormat = "EEE MMM d, h:mm a"
    return f
}()

private let dayFormatter: DateFormatter = {
    let f = DateFormatter()
    f.dateFormat = "EEEE, MMMM d"
    return f
}()

func formatTime(_ date: Date) -> String { timeFormatter.string(from: date) }
func formatDateTime(_ date: Date) -> String { dateTimeFormatter.string(from: date) }
func formatDay(_ date: Date) -> String { dayFormatter.string(from: date) }

/// "2h 15m ago", "3d ago", or "just now"
func elapsed(_ date: Date?, now: Date = Date()) -> String {
    guard let date else { return "no record" }
    let mins = Int(now.timeIntervalSince(date)) / 60
    switch mins {
    case ..<1: return "just now"
    case ..<60: return "\(mins)m ago"
    case ..<1440: return "\(mins / 60)h \(mins % 60)m ago"
    default: return "\(mins / 1440)d ago"
    }
}
