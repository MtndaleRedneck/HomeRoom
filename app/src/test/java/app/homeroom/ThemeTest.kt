package app.homeroom

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Theme is dark-only: the palette values in C are fixed dark and no light
// branch exists anymore.
@RunWith(RobolectricTestRunner::class)
class ThemeTest {
    private val app get() = org.robolectric.RuntimeEnvironment.getApplication()

    @Test fun paletteIsFixedDark() {
        Theme.applyTo(app)
        assertEquals("bg is the fixed dark charcoal", 0xFF1B1B1E.toInt(), C.bg)
        assertEquals("muted is the fixed gray", 0xFFA0A0AA.toInt(), C.muted)
    }

    @Test fun labelIsDark() {
        assertEquals("Dark", Theme.label(app))
    }
}
