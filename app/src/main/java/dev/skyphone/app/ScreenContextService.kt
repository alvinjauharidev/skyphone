package dev.skyphone.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference

class ScreenContextService : AccessibilityService() {
    @Volatile private var lastOtherAppSnapshot: String? = null
    @Volatile private var lastOtherAppSnapshotAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            event.source?.let { source ->
                val otherApp = source.packageName?.toString()
                source.recycle()
                if (!otherApp.isNullOrBlank() && otherApp != packageName) {
                    val snapshot = readScreen()?.takeUnless {
                        it.lineSequence().firstOrNull()?.removePrefix("App: ") == packageName
                    }
                    if (!snapshot.isNullOrBlank()) {
                        lastOtherAppSnapshot = snapshot
                        lastOtherAppSnapshotAt = System.currentTimeMillis()
                    }
                }
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        instance.set(this)
    }

    override fun onDestroy() {
        instance.compareAndSet(this, null)
        super.onDestroy()
    }

    companion object {
        private val instance = AtomicReference<ScreenContextService?>()

        fun connected(): Boolean = instance.get() != null

        fun snapshot(): String? = instance.get()?.readScreen()

        fun snapshotOtherApp(ownPackage: String): String? = instance.get()?.let { service ->
            service.lastOtherAppSnapshot?.takeIf { service.lastOtherAppSnapshotAt > 0L }
                ?.takeUnless { it.lineSequence().firstOrNull()?.removePrefix("App: ") == ownPackage }
        }

    }

    private fun readScreen(): String? {
        val root = rootInActiveWindow ?: return null
        val result = StringBuilder()
        var count = 0

        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 24 || count >= 180) return
            count++
            val className = node.className?.toString().orEmpty().substringAfterLast('.')
            val text = when {
                node.isPassword -> "[password hidden]"
                else -> node.text?.toString().orEmpty().ifBlank { node.contentDescription?.toString().orEmpty() }
            }.replace(Regex("\\s+"), " ").trim().take(120)
            if (text.isNotBlank()) {
                result.append("  ".repeat(depth)).append(className).append(": ").append(text).append('\n')
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, depth + 1)
                child.recycle()
            }
        }

        try {
            result.append("App: ").append(root.packageName?.toString().orEmpty()).append('\n')
            visit(root, 0)
            return result.toString().takeIf(String::isNotBlank)
        } finally {
            root.recycle()
        }
    }
}
