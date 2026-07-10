import WidgetKit

/// Keeps the home-screen widget's suction status in sync with in-app changes.
enum WidgetRefresh {
    static func request() {
        WidgetCenter.shared.reloadAllTimelines()
    }
}
