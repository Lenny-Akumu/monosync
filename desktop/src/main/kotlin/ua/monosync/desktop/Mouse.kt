package ua.monosync.desktop

import java.awt.AWTEvent
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.MouseEvent

/** Side buttons: 4 and 5 on Windows; on Linux 4 and 5 are the sideways wheel, the side buttons come as 6 and 7. */
fun sideStep(button: Int, linux: Boolean): Int = when (button) {
    if (linux) 6 else 4 -> -1
    if (linux) 7 else 5 -> 1
    else -> 0
}

fun mouseSteps(back: () -> Unit, forward: () -> Unit): () -> Unit {
    val linux = System.getProperty("os.name").startsWith("Linux")
    val l = AWTEventListener { e ->
        if (e.id == MouseEvent.MOUSE_PRESSED) when (sideStep((e as MouseEvent).button, linux)) { -1 -> back(); 1 -> forward() }
    }
    val kit = Toolkit.getDefaultToolkit()
    kit.addAWTEventListener(l, AWTEvent.MOUSE_EVENT_MASK)
    return { kit.removeAWTEventListener(l) }
}
