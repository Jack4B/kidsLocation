package app.starlingmap.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// The line icons of the web tab bar, so both faces of the app use one set.
internal object Icons {
    private fun line(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (p in paths) {
                addPath(
                    pathData = addPathNodes(p),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val People = line(
        "people",
        "M6 8a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        "M3 20c0-3.3 2.7-6 6-6s6 2.7 6 6",
        "M14.5 9a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0",
        "M17 14c2.8 0 4.5 2.2 4.5 5",
    )
    val Chat = line("chat", "M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-7l-5 4v-4H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z")
    val Pin = line("pin", "M12 21s-6-5.5-6-10a6 6 0 0 1 12 0c0 4.5-6 10-6 10z", "M9.8 11a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0")
    val Map = line("map", "M9 4L3 6v14l6-2 6 2 6-2V4l-6 2-6-2z", "M9 4v14", "M15 6v14")
    val Settings = line(
        "settings",
        "M4 7h9", "M17 7h3", "M4 17h3", "M11 17h9",
        "M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        "M7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
    )
    val Share = line(
        "share",
        "M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0",
        "M7.5 7.5a6.5 6.5 0 0 0 0 9", "M16.5 7.5a6.5 6.5 0 0 1 0 9",
        "M4.7 4.7a10.3 10.3 0 0 0 0 14.6", "M19.3 4.7a10.3 10.3 0 0 1 0 14.6",
    )
    val Bell = line("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15L6 16z", "M10 21h4")
    val Shield = line("shield", "M12 3l7 3v5c0 5-3 8.5-7 10-4-1.5-7-5-7-10V6l7-3z")
    val Lock = line("lock", "M7 11h10a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2z", "M8 11V8a4 4 0 0 1 8 0v3")
    val Route = line(
        "route",
        "M4 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M16 6a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        "M8 18h7a3.5 3.5 0 0 0 0-7H9a3.5 3.5 0 0 1 0-7h7",
    )
    val Sun = line(
        "sun",
        "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
        "M12 3v2", "M12 19v2", "M3 12h2", "M19 12h2",
        "M5.6 5.6l1.4 1.4", "M17 17l1.4 1.4", "M18.4 5.6L17 7", "M7 17l-1.4 1.4",
    )
    val Phone = line("phone", "M9.5 3h5a2.5 2.5 0 0 1 2.5 2.5v13a2.5 2.5 0 0 1 -2.5 2.5h-5a2.5 2.5 0 0 1 -2.5 -2.5v-13a2.5 2.5 0 0 1 2.5 -2.5z", "M11 18h2")
    val Home = line("home", "M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4v-6h-6v6H5a1 1 0 0 1-1-1z")
    val School = line("school", "M3 9l9-5 9 5-9 5z", "M7 11.5V16c3 2.5 7 2.5 10 0v-4.5")
    val Car = line("car", "M4 16v-4l2-5h12l2 5v4z", "M4 12h16", "M7 16v2", "M17 16v2")
    val Check = line("check", "M5 12.5l4.5 4.5L19 7.5")
    val Close = line("close", "M6 6l12 12", "M18 6L6 18")
    val Back = line("back", "M15 5l-7 7 7 7")
    val Next = line("next", "M9 5l7 7-7 7")
}
