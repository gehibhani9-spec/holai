package com.ultron.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class UltronService : AccessibilityService() {
    companion object { var i: UltronService? = null }
    override fun onServiceConnected() { i = this }
    override fun onUnbind(x: Intent?): Boolean { i = null; return super.onUnbind(x) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun click(t: String): Boolean {
        val r = rootInActiveWindow ?: return false
        for (x in r.findAccessibilityNodeInfosByText(t)) {
            var c: AccessibilityNodeInfo? = x
            while (c != null && !c.isClickable) c = c.parent
            if (c != null) return c.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        return false
    }

    private fun scrollable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (n.isScrollable) return n
        for (k in 0 until n.childCount) { val c = n.getChild(k) ?: continue; scrollable(c)?.let { return it } }
        return null
    }

    fun scroll(down: Boolean): Boolean {
        val r = rootInActiveWindow ?: return false
        val a = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return scrollable(r)?.performAction(a) ?: false
    }

    fun type(t: String): Boolean {
        val f = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t)
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }
}
