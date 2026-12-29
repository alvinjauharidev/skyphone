package dev.skyphone.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference

class ScreenContextService : AccessibilityService() {
    @Volatile private var lastOtherAppSnapshot: String? = null
    @Volatile private var lastOtherAppSnapshotAt = 0L
    @Volatile private var lastOtherPackage: String? = null
    @Volatile private var cachedClickables: List<ClickTarget> = emptyList()
    @Volatile private var cachedEditables: List<EditableTarget> = emptyList()
    @Volatile private var lastTargetCacheRefreshAt = 0L
    private var overlayView: View? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val eventPackage = event?.packageName?.toString().orEmpty()
        val stateChanged = event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (stateChanged && isTargetablePackage(eventPackage)) {
            lastOtherPackage = eventPackage
            cachedClickables = emptyList()
            cachedEditables = emptyList()
        }
        if (stateChanged && isTargetablePackage(eventPackage)) {
            refreshTargetCaches(eventPackage, force = true)
        } else if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            eventPackage == lastOtherPackage && isTargetablePackage(eventPackage)
        ) {
            refreshTargetCaches(eventPackage, force = false)
        }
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
        removeOverlay()
        instance.compareAndSet(this, null)
        super.onDestroy()
    }

    private fun isTargetablePackage(packageName: String): Boolean =
        packageName.isNotBlank() && packageName != this.packageName && packageName != SYSTEM_UI_PACKAGE &&
            runCatching { packageManager.getLaunchIntentForPackage(packageName) != null }.getOrDefault(false)

    private fun refreshTargetCaches(targetPackage: String, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastTargetCacheRefreshAt < 500L) return
        val windows = windows
        for (window in windows) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = window.root ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg == targetPackage) {
                cachedClickables = readClickableTargetsFrom(root, pkg)
                cachedEditables = readEditableTargetsFrom(root, pkg)
                lastTargetCacheRefreshAt = now
                root.recycle()
                return
            }
            root.recycle()
        }
    }

    private fun showActionOverlay(ownPackage: String, preview: String, action: OverlayAction): Boolean {
        removeOverlay()
        val manager = getSystemService(WindowManager::class.java) ?: return false
        val density = resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val panelWidth = minOf(screenWidth - px(24), px(420))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(12), px(16), px(8))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = px(14).toFloat()
                setStroke(px(1), Color.LTGRAY)
            }
        }
        val previewView = TextView(this).apply {
            text = preview
            setTextColor(Color.BLACK)
            textSize = 14f
            maxLines = 5
            setPadding(0, 0, 0, px(4))
        }
        panel.addView(previewView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val confirm = Button(this).apply {
            text = "Confirm"
            isAllCaps = false
            textSize = 14f
        }
        val cancel = Button(this).apply {
            text = "Cancel"
            isAllCaps = false
            textSize = 14f
        }
        buttons.addView(confirm, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        buttons.addView(cancel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        panel.addView(buttons, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        confirm.setOnClickListener {
            confirm.isEnabled = false
            val result = when (action) {
                is OverlayAction.Click -> if (performTargetClick(ownPackage, action.fingerprint)) {
                    "Tap performed"
                } else {
                    "Target changed or click failed; no action performed"
                }
                is OverlayAction.SetText -> if (performSetText(ownPackage, action.fingerprint, action.value)) {
                    "Text set"
                } else {
                    "Field changed or action failed; no text set"
                }
            }
            previewView.text = "$preview\n$result"
            confirm.visibility = View.GONE
            cancel.text = "Close"
        }
        cancel.setOnClickListener { removeOverlay() }

        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = px(16)
        }
        return try {
            manager.addView(panel, params)
            overlayView = panel
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        runCatching { getSystemService(WindowManager::class.java)?.removeView(view) }
        overlayView = null
    }

    companion object {
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        private val instance = AtomicReference<ScreenContextService?>()

        fun connected(): Boolean = instance.get() != null

        fun snapshot(): String? = instance.get()?.readScreen()

        fun snapshotOtherApp(ownPackage: String): String? = instance.get()?.let { service ->
            service.lastOtherAppSnapshot?.takeIf { service.lastOtherAppSnapshotAt > 0L }
                ?.takeUnless { it.lineSequence().firstOrNull()?.removePrefix("App: ") == ownPackage }
        }

        fun clickableTargets(ownPackage: String): List<ClickTarget> = inspectClickableTargets(ownPackage)?.targets.orEmpty()

        fun inspectClickableTargets(ownPackage: String): ClickInspection? = instance.get()?.let { service ->
            val liveRoot = service.activeOtherRoot(ownPackage)
            if (liveRoot != null) {
                try {
                    val pkg = liveRoot.packageName?.toString().orEmpty()
                    val live = service.readClickableTargetsFrom(liveRoot, pkg)
                    service.cachedClickables = live
                    ClickInspection(pkg, live, fromCache = false)
                } finally {
                    liveRoot.recycle()
                }
            } else {
                val cached = service.cachedClickables
                cached.takeIf { it.isNotEmpty() }?.let { ClickInspection(it.first().packageName, it, fromCache = true) }
            }
        }

        fun clickTarget(ownPackage: String, fingerprint: String): Boolean =
            instance.get()?.performTargetClick(ownPackage, fingerprint) ?: false

        fun editableTargets(ownPackage: String): List<EditableTarget> = inspectEditableTargets(ownPackage)?.targets.orEmpty()

        fun inspectEditableTargets(ownPackage: String): EditableInspection? = instance.get()?.let { service ->
            val liveRoot = service.activeOtherRoot(ownPackage)
            if (liveRoot != null) {
                try {
                    val pkg = liveRoot.packageName?.toString().orEmpty()
                    val live = service.readEditableTargetsFrom(liveRoot, pkg)
                    service.cachedEditables = live
                    EditableInspection(pkg, live, fromCache = false)
                } finally {
                    liveRoot.recycle()
                }
            } else {
                val cached = service.cachedEditables.filterNot { it.password }
                cached.takeIf { it.isNotEmpty() }?.let { EditableInspection(it.first().packageName, it, fromCache = true) }
            }
        }

        fun currentTargetPackage(ownPackage: String): String? = instance.get()?.let { service ->
            val root = service.activeOtherRoot(ownPackage) ?: return@let null
            try { root.packageName?.toString() } finally { root.recycle() }
        }

        fun setTargetText(ownPackage: String, fingerprint: String, value: String): Boolean =
            instance.get()?.performSetText(ownPackage, fingerprint, value) ?: false

        fun showActionPanel(ownPackage: String, preview: String, action: OverlayAction): Boolean =
            instance.get()?.showActionOverlay(ownPackage, preview, action) ?: false

        fun dismissActionPanel() {
            instance.get()?.removeOverlay()
        }

    }

    sealed interface OverlayAction {
        data class Click(val fingerprint: String) : OverlayAction
        data class SetText(val fingerprint: String, val value: String) : OverlayAction
    }

    data class ClickTarget(val packageName: String, val fingerprint: String, val label: String, val bounds: String)
    data class ClickInspection(val packageName: String, val targets: List<ClickTarget>, val fromCache: Boolean)
    data class EditableTarget(val packageName: String, val fingerprint: String, val label: String, val bounds: String, val password: Boolean)
    data class EditableInspection(val packageName: String, val targets: List<EditableTarget>, val fromCache: Boolean)

    private fun activeOtherRoot(ownPackage: String): AccessibilityNodeInfo? {
        val allWindows = windows
        val preferred = lastOtherPackage?.takeIf { it != ownPackage && it != SYSTEM_UI_PACKAGE }

        if (preferred != null) {
            for (window in allWindows) {
                val root = window.root ?: continue
                val packageName = root.packageName?.toString().orEmpty()
                if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION && packageName == preferred) return root
                root.recycle()
            }
        }

        for (window in allWindows) {
            if (!window.isActive && !window.isFocused) continue
            val root = window.root ?: continue
            val packageName = root.packageName?.toString().orEmpty()
            if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                packageName.isNotBlank() && packageName != ownPackage && packageName != SYSTEM_UI_PACKAGE
            ) return root
            root.recycle()
        }
        return null
    }

    private fun readClickableTargets(ownPackage: String): List<ClickTarget> {
        val root = activeOtherRoot(ownPackage) ?: return emptyList()
        val packageName = root.packageName?.toString().orEmpty()
        return try {
            readClickableTargetsFrom(root, packageName)
        } finally {
            root.recycle()
        }
    }

    private fun readClickableTargetsFrom(root: AccessibilityNodeInfo, packageName: String): List<ClickTarget> {
        val targets = mutableListOf<ClickTarget>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 20 || targets.size >= 60) return
            val label = node.text?.toString().orEmpty().ifBlank { node.contentDescription?.toString().orEmpty() }
            if (node.isVisibleToUser && node.isClickable && label.isNotBlank() && !node.isPassword) {
                val bounds = Rect().also(node::getBoundsInScreen)
                targets += ClickTarget(packageName, fingerprint(packageName, label, bounds), label.take(100),
                    "${bounds.left},${bounds.top}–${bounds.right},${bounds.bottom}")
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { child ->
                visit(child, depth + 1)
                child.recycle()
            }
        }
        visit(root, 0)
        return targets.distinctBy { it.fingerprint }
    }

    private fun performTargetClick(ownPackage: String, fingerprint: String): Boolean {
        val root = activeOtherRoot(ownPackage) ?: return false
        val packageName = root.packageName?.toString().orEmpty()
        var clicked = false
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (clicked || depth > 20) return
            val label = node.text?.toString().orEmpty().ifBlank { node.contentDescription?.toString().orEmpty() }
            val bounds = Rect().also(node::getBoundsInScreen)
            if (node.isVisibleToUser && node.isClickable && label.isNotBlank() && !node.isPassword &&
                fingerprint(packageName, label, bounds) == fingerprint
            ) clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (!clicked) for (i in 0 until node.childCount) node.getChild(i)?.let { child ->
                visit(child, depth + 1)
                child.recycle()
            }
        }
        try { visit(root, 0) } finally { root.recycle() }
        return clicked
    }

    private fun readEditableTargetsFrom(root: AccessibilityNodeInfo, packageName: String): List<EditableTarget> {
        val targets = mutableListOf<EditableTarget>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 20 || targets.size >= 30) return
            if (node.isVisibleToUser && node.isEditable) {
                val label = node.hintText?.toString().orEmpty().ifBlank { node.text?.toString().orEmpty() }.ifBlank { "Editable field" }
                val bounds = Rect().also(node::getBoundsInScreen)
                targets += EditableTarget(packageName, fingerprint(packageName, label, bounds), label.take(100),
                    "${bounds.left},${bounds.top}–${bounds.right},${bounds.bottom}", node.isPassword)
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> visit(child, depth + 1); child.recycle() }
        }
        visit(root, 0)
        return targets.distinctBy { it.fingerprint }
    }

    private fun performSetText(ownPackage: String, fingerprint: String, value: String): Boolean {
        val root = activeOtherRoot(ownPackage) ?: return false
        val packageName = root.packageName?.toString().orEmpty()
        var changed = false
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (changed || depth > 20) return
            if (node.isVisibleToUser && node.isEditable && !node.isPassword) {
                val label = node.hintText?.toString().orEmpty().ifBlank { node.text?.toString().orEmpty() }.ifBlank { "Editable field" }
                val bounds = Rect().also(node::getBoundsInScreen)
                if (fingerprint(packageName, label, bounds) == fingerprint) {
                    val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
                    changed = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                }
            }
            if (!changed) for (i in 0 until node.childCount) node.getChild(i)?.let { child -> visit(child, depth + 1); child.recycle() }
        }
        try { visit(root, 0) } finally { root.recycle() }
        return changed
    }

    private fun fingerprint(packageName: String, label: String, bounds: Rect): String =
        MessageDigest.getInstance("SHA-256").digest("$packageName|$label|${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}".toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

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
