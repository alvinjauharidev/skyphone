package dev.skyphone.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference

class ScreenContextService : AccessibilityService() {
    @Volatile private var lastWindowChangeAt = 0L
    @Volatile private var lastOtherAppSnapshot: String? = null
    @Volatile private var lastOtherAppSnapshotAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            lastWindowChangeAt = System.currentTimeMillis()
            val ownPackage = packageName
            val snapshot = readScreen()?.takeUnless { it.lineSequence().firstOrNull()?.removePrefix("App: ") == ownPackage }
            if (!snapshot.isNullOrBlank()) {
                lastOtherAppSnapshot = snapshot
                lastOtherAppSnapshotAt = System.currentTimeMillis()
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

        fun pressBack(): Boolean = instance.get()?.performGlobalAction(GLOBAL_ACTION_BACK) ?: false

        fun inspectTarget(ownPackage: String): ScreenState? = instance.get()?.readState(ownPackage)
    }

    data class ScreenState(val packageName: String, val fingerprint: String, val summary: String)

    private fun readState(ownPackage: String): ScreenState? {
        val window = windows.firstOrNull { it.isActive && it.root?.packageName?.toString() != ownPackage }
            ?: windows.firstOrNull { it.isFocused && it.root?.packageName?.toString() != ownPackage }
            ?: windows.firstOrNull { it.root?.packageName?.toString() != ownPackage }
            ?: return null
        val root = window.root ?: return null
        try {
            val packageName = root.packageName?.toString().orEmpty()
            if (packageName.isBlank() || packageName == ownPackage) return null
            val summary = StringBuilder()
            var count = 0
            fun visit(node: AccessibilityNodeInfo, depth: Int) {
                if (depth > 20 || count >= 120) return
                count++
                if (node.isVisibleToUser) {
                    val value = if (node.isPassword) "[password]" else
                        node.text?.toString().orEmpty().ifBlank { node.contentDescription?.toString().orEmpty() }
                    if (value.isNotBlank()) summary.append(value.trim().replace(Regex("\\s+"), " ").take(100)).append('|')
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let { child ->
                    visit(child, depth + 1)
                    child.recycle()
                }
            }
            visit(root, 0)
            val content = summary.toString()
            if (content.isBlank()) return null
            val digest = MessageDigest.getInstance("SHA-256").digest("$packageName|$content".toByteArray())
                .take(12).joinToString("") { "%02x".format(it) }
            return ScreenState(packageName, digest, content.take(500))
        } finally {
            root.recycle()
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
