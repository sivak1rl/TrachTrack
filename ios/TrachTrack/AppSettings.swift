import Foundation
import Observation

/// Care intervals and reminder preferences, UserDefaults-backed
/// (mirrors android/.../data/Settings.kt). A nil interval means that
/// overdue highlighting / reminder is off. Lives in the app-group suite
/// so the widget could read it later.
@Observable
final class AppSettings {
    static let shared = AppSettings()

    private let defaults: UserDefaults

    var trachChangeIntervalDays: Int? {
        didSet { write(Self.keyTrachDays, trachChangeIntervalDays) }
    }
    var tieChangeIntervalHours: Int? {
        didSet { write(Self.keyTieHours, tieChangeIntervalHours) }
    }
    var goBagCheckIntervalDays: Int? {
        didSet { write(Self.keyGoBagDays, goBagCheckIntervalDays) }
    }
    var remindersEnabled: Bool {
        didSet { defaults.set(remindersEnabled, forKey: Self.keyReminders) }
    }
    var lastGoBagResetAt: Date? {
        didSet { defaults.set(lastGoBagResetAt, forKey: Self.keyGoBagReset) }
    }
    /// True once the default go-bag list has been seeded, so an intentionally
    /// emptied list is never silently refilled.
    var goBagSeeded: Bool {
        didSet { defaults.set(goBagSeeded, forKey: Self.keyGoBagSeeded) }
    }

    private init() {
        defaults = UserDefaults(suiteName: appGroupID) ?? .standard
        trachChangeIntervalDays = Self.readInt(defaults, Self.keyTrachDays)
        tieChangeIntervalHours = Self.readInt(defaults, Self.keyTieHours)
        goBagCheckIntervalDays = Self.readInt(defaults, Self.keyGoBagDays)
        remindersEnabled = defaults.bool(forKey: Self.keyReminders)
        lastGoBagResetAt = defaults.object(forKey: Self.keyGoBagReset) as? Date
        goBagSeeded = defaults.bool(forKey: Self.keyGoBagSeeded)
    }

    private func write(_ key: String, _ value: Int?) {
        if let value { defaults.set(value, forKey: key) } else { defaults.removeObject(forKey: key) }
    }

    private static func readInt(_ defaults: UserDefaults, _ key: String) -> Int? {
        defaults.object(forKey: key) == nil ? nil : defaults.integer(forKey: key)
    }

    private static let keyTrachDays = "trach_change_interval_days"
    private static let keyTieHours = "tie_change_interval_hours"
    private static let keyGoBagDays = "gobag_check_interval_days"
    private static let keyReminders = "reminders_enabled"
    private static let keyGoBagReset = "last_gobag_reset_at"
    private static let keyGoBagSeeded = "gobag_seeded"
}
