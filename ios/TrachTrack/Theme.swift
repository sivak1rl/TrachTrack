import SwiftUI
import UIKit

// Palette ported from android/.../ui/theme/Theme.kt.
// Dark mode matters here: a lot of trach care happens at 3 AM — keep it dim.

extension Color {
    init(hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }

    /// Light/dark adaptive color.
    static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(UIColor { trait in
            let hex = trait.userInterfaceStyle == .dark ? dark : light
            return UIColor(
                red: CGFloat((hex >> 16) & 0xFF) / 255,
                green: CGFloat((hex >> 8) & 0xFF) / 255,
                blue: CGFloat(hex & 0xFF) / 255,
                alpha: 1
            )
        })
    }
}

enum Theme {
    static let primary = Color.adaptive(light: 0x00696D, dark: 0x80D4D8)
    static let onPrimary = Color.adaptive(light: 0xFFFFFF, dark: 0x003739)
    static let primaryContainer = Color.adaptive(light: 0x9CF1F4, dark: 0x004F52)
    static let onPrimaryContainer = Color.adaptive(light: 0x002021, dark: 0x9CF1F4)
    static let secondaryContainer = Color.adaptive(light: 0xCCE8E8, dark: 0x324B4C)
    static let tertiary = Color.adaptive(light: 0x8C4A60, dark: 0xFFB1C5)
    static let background = Color.adaptive(light: 0xF4FBFA, dark: 0x0E1514)
    static let surfaceVariant = Color.adaptive(light: 0xDAE4E4, dark: 0x1C2423)
    static let onSurfaceVariant = Color.adaptive(light: 0x3F4949, dark: 0xBEC9C8)
    static let error = Color.adaptive(light: 0xBA1A1A, dark: 0xFFB4AB)
    static let errorContainer = Color.adaptive(light: 0xFFDAD6, dark: 0x93000A)
    static let onErrorContainer = Color.adaptive(light: 0x410002, dark: 0xFFDAD6)
}
