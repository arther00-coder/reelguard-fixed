package com.example.service

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.engine.InstagramScreenContext

data class NodeAnalysisResult(
    val context: InstagramScreenContext,
    val reelSignature: String? = null,
    val hasScrollableReelPager: Boolean = false,
    val isFeedTabSelected: Boolean = false,
    val isReelsTabSelected: Boolean = false,
    val matchedReason: String = "",
)

/**
 * Inspects Instagram's live AccessibilityNodeInfo hierarchy locally on-device.
 * No text or content is ever stored or transmitted.
 *
 * Strictly distinguishes inline Feed Reel previews from the full-screen Reels viewer
 * by checking viewer-specific resource IDs, visibility, screen bounds, and active tab state,
 * while preserving DM Reels detection unchanged.
 */
object InstagramNodeAnalyzer {

    const val INSTAGRAM_PACKAGE = "com.instagram.android"
    private const val MAX_TRAVERSAL_NODES = 400

    // Minimum fraction of the Instagram window bounds required for a node to count as full-screen.
    private const val FULL_SCREEN_MIN_WIDTH_RATIO = 0.85f
    private const val FULL_SCREEN_MIN_HEIGHT_RATIO = 0.55f

    // Preserved strictly for the DM Reels path so DM Reels behavior remains unchanged.
    private val legacyDmReelKeywords = listOf(
        "clips_viewer",
        "clips_video",
        "clips_media",
        "clips_author",
        "clips_ufi",
        "clips_like",
        "clips_comment",
        "reel_viewer",
    )

    // Strict full-screen Reels viewer container/pager IDs (never inline feed card labels).
    private val fullScreenViewerKeywords = listOf(
        "clips_viewer_view_pager",
        "clips_viewer_container",
        "clips_viewer_fragment",
        "clips_viewer_video_layout",
        "clips_viewer_root",
        "clips_viewer_overlay",
        "reel_viewer_root",
        "reel_viewer_view_pager",
        "clips_viewer",
    )

    // Substrings indicating a button/entry/preview rather than the full-screen viewer itself.
    private val viewerExcludeKeywords = listOf(
        "entry",
        "button",
        "preview",
        "thumbnail",
        "badge",
        "icon",
        "header",
        "cta",
        "card",
    )

    // Main feed chrome indicators to prevent inline feed Reels from ever triggering the blocker.
    private val feedChromeKeywords = listOf(
        "main_feed",
        "feed_list",
        "sticky_header_list",
        "feed_stories_tray",
        "tray_container",
        "row_feed_profile_header",
        "row_feed_photo_profile_header",
        "row_feed_textview_comments",
        "row_feed_button_like",
        "refreshable_list_view",
    )

    private val dmChatViewIdKeywords = listOf(
        "row_thread_composer",
        "direct_thread",
        "direct_inbox",
        "message_list",
        "thread_fragment",
        "direct_private_share",
    )

    private val dmReelInlineReplyKeywords = listOf(
        "direct_reply",
        "reply_in_chat",
        "clips_direct",
        "send_message_to",
    )

    /**
     * Pure classification helper for testing full-screen vs inline feed logic on the JVM.
     */
    internal fun isBoundsFullScreen(
        nodeWidth: Int,
        nodeHeight: Int,
        rootWidth: Int,
        rootHeight: Int,
    ): Boolean {
        if (rootWidth <= 0 || rootHeight <= 0) return false
        return nodeWidth >= (rootWidth * FULL_SCREEN_MIN_WIDTH_RATIO).toInt() &&
            nodeHeight >= (rootHeight * FULL_SCREEN_MIN_HEIGHT_RATIO).toInt()
    }

    /**
     * Pure decision helper mapping collected signals to the final screen context.
     */
    internal fun classifySignals(
        hasLegacyDmReelSignal: Boolean,
        hasFullScreenClipsViewer: Boolean,
        hasDmReelReply: Boolean,
        wasRecentlyInDmChat: Boolean,
        hasDmChatChrome: Boolean,
        isReelsTabSelected: Boolean,
        isFeedTabSelected: Boolean,
        hasFeedChrome: Boolean,
    ): InstagramScreenContext = when {
        // 1. DM Reels path preserved strictly as before (playable until scroll).
        (hasLegacyDmReelSignal || hasFullScreenClipsViewer) &&
            !isReelsTabSelected &&
            (hasDmReelReply || wasRecentlyInDmChat) -> InstagramScreenContext.DM_REEL

        // 2. Reels tab actively selected (full-screen Reels tab viewer).
        isReelsTabSelected && !isFeedTabSelected -> InstagramScreenContext.NON_DM_REEL

        // 3. Full-screen Reels viewer opened from Explore, Profile, hashtag, etc.
        // Never trigger when feed tab + feed chrome are visible (inline feed Reel preview).
        hasFullScreenClipsViewer && (!isFeedTabSelected || !hasFeedChrome) ->
            InstagramScreenContext.NON_DM_REEL

        // 4. Direct message chat list / thread.
        hasDmChatChrome -> InstagramScreenContext.DIRECT_CHAT

        // 5. Main feed (including inline Reels previews) or other non-Reels screens.
        else -> InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER
    }

    /**
     * Finds Instagram's live root node from interactive windows, never mistaking
     * ReelGuard's own TYPE_ACCESSIBILITY_OVERLAY window for Instagram.
     */
    fun findInstagramRootNode(
        windows: List<AccessibilityWindowInfo>?,
        activeRoot: AccessibilityNodeInfo?,
    ): AccessibilityNodeInfo? {
        if (!windows.isNullOrEmpty()) {
            for (window in windows) {
                if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val root = window.root ?: continue
                if (root.packageName?.toString() == INSTAGRAM_PACKAGE) {
                    return root
                }
            }
        }
        return if (activeRoot?.packageName?.toString() == INSTAGRAM_PACKAGE) {
            activeRoot
        } else {
            null
        }
    }

    /**
     * Returns the package name of the topmost application window if accessible.
     * Skips accessibility overlays, system bars, and soft keyboards.
     */
    fun detectForegroundAppPackage(
        windows: List<AccessibilityWindowInfo>?,
        activeRoot: AccessibilityNodeInfo?,
        ownPackageName: String,
    ): String? {
        if (!windows.isNullOrEmpty()) {
            for (window in windows) {
                if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val pkg = window.root?.packageName?.toString()
                if (!pkg.isNullOrEmpty() && pkg != ownPackageName) {
                    return pkg
                }
            }
        }
        val fallbackPkg = activeRoot?.packageName?.toString()
        return if (!fallbackPkg.isNullOrEmpty() && fallbackPkg != ownPackageName) {
            fallbackPkg
        } else {
            null
        }
    }

    /**
     * Returns true if Instagram currently owns a visible TYPE_APPLICATION window.
     */
    fun isInstagramInForeground(
        windows: List<AccessibilityWindowInfo>?,
        activeRoot: AccessibilityNodeInfo?,
    ): Boolean {
        if (!windows.isNullOrEmpty()) {
            for (window in windows) {
                if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                if (window.root?.packageName?.toString() == INSTAGRAM_PACKAGE) {
                    return true
                }
            }
        }
        return activeRoot?.packageName?.toString() == INSTAGRAM_PACKAGE
    }

    /**
     * Returns true if the given windowId belongs to ReelGuard's TYPE_ACCESSIBILITY_OVERLAY.
     */
    fun isOwnOverlayWindow(
        windowId: Int,
        windows: List<AccessibilityWindowInfo>?,
        ownPackageName: String,
    ): Boolean {
        if (windowId == -1 || windows.isNullOrEmpty()) return false
        for (window in windows) {
            if (window.id != windowId) continue
            if (window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) {
                val rootPkg = window.root?.packageName?.toString()
                return rootPkg == null || rootPkg == ownPackageName
            }
        }
        return false
    }

    fun analyze(
        rootNode: AccessibilityNodeInfo?,
        packageName: CharSequence?,
        wasRecentlyInDmChat: Boolean,
    ): NodeAnalysisResult {
        if (rootNode == null || packageName?.toString() != INSTAGRAM_PACKAGE) {
            return NodeAnalysisResult(
                context = InstagramScreenContext.OUTSIDE_INSTAGRAM,
                matchedReason = "root_null_or_pkg=$packageName",
            )
        }

        val rootBounds = Rect()
        rootNode.getBoundsInScreen(rootBounds)
        val rootWidth = rootBounds.width()
        val rootHeight = rootBounds.height()
        val nodeBounds = Rect()

        var hasLegacyDmReelSignal = false
        var hasFullScreenClipsViewer = false
        var isReelsTabSelected = false
        var isFeedTabSelected = false
        var hasFeedChrome = false
        var hasDmChatChrome = false
        var hasDmReelReply = false
        var hasScrollablePager = false
        var reelAuthorOrCaptionSig: String? = null
        var matchedViewInfo = ""

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_TRAVERSAL_NODES) {
            val node = queue.removeFirst()
            visited++

            val viewId = node.viewIdResourceName?.lowercase().orEmpty()
            val className = node.className?.toString()?.lowercase().orEmpty()
            val contentDesc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim().orEmpty()
            val visible = node.isVisibleToUser

            val isNavTabLike = className.contains("button") ||
                className.contains("tab") ||
                className.contains("imageview") ||
                className.contains("framelayout") ||
                className.contains("viewgroup")

            // 1. Legacy DM Reel signal (strictly preserved for DM Reels path).
            if (legacyDmReelKeywords.any { viewId.contains(it) }) {
                hasLegacyDmReelSignal = true
            }

            // 2. Bottom navigation tab selection (only visible & selected tabs count).
            if (visible && node.isSelected) {
                if (viewId.contains("clips_tab") || (contentDesc == "reels" && isNavTabLike)) {
                    isReelsTabSelected = true
                    matchedViewInfo = if (viewId.contains("clips_tab")) "tab:clips_tab" else "tab:desc_reels"
                }
                if (viewId.contains("feed_tab") || (contentDesc == "home" && isNavTabLike)) {
                    isFeedTabSelected = true
                }
            }

            // 3. Full-screen Reels viewer container check with bounds verification.
            if (visible && !hasFullScreenClipsViewer && viewId.isNotEmpty()) {
                val excluded = viewerExcludeKeywords.any { viewId.contains(it) }
                val viewerHit = if (!excluded) {
                    fullScreenViewerKeywords.firstOrNull { viewId.contains(it) }
                } else {
                    null
                }
                if (viewerHit != null) {
                    node.getBoundsInScreen(nodeBounds)
                    if (isBoundsFullScreen(nodeBounds.width(), nodeBounds.height(), rootWidth, rootHeight)) {
                        hasFullScreenClipsViewer = true
                        if (matchedViewInfo.isEmpty()) {
                            matchedViewInfo = "viewer:$viewerHit(${nodeBounds.width()}x${nodeBounds.height()}/${rootWidth}x${rootHeight})"
                        }
                    }
                }
            }

            // 4. Feed chrome indicators (to exclude inline feed Reels previews).
            if (visible && feedChromeKeywords.any { viewId.contains(it) }) {
                hasFeedChrome = true
            }

            // 5. DM chat chrome & reply indicators.
            if (dmChatViewIdKeywords.any { viewId.contains(it) }) {
                hasDmChatChrome = true
            }

            if (dmReelInlineReplyKeywords.any { viewId.contains(it) || contentDesc.contains(it) }) {
                hasDmReelReply = true
            }

            if (
                (hasLegacyDmReelSignal || hasFullScreenClipsViewer || isReelsTabSelected) &&
                node.isScrollable &&
                (className.contains("viewpager") ||
                    className.contains("recyclerview") ||
                    viewId.contains("pager"))
            ) {
                hasScrollablePager = true
            }

            if (
                reelAuthorOrCaptionSig == null &&
                (viewId.contains("clips_author") || viewId.contains("username")) &&
                text.isNotEmpty()
            ) {
                reelAuthorOrCaptionSig = text
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        val resolvedContext = classifySignals(
            hasLegacyDmReelSignal = hasLegacyDmReelSignal,
            hasFullScreenClipsViewer = hasFullScreenClipsViewer,
            hasDmReelReply = hasDmReelReply,
            wasRecentlyInDmChat = wasRecentlyInDmChat,
            hasDmChatChrome = hasDmChatChrome,
            isReelsTabSelected = isReelsTabSelected,
            isFeedTabSelected = isFeedTabSelected,
            hasFeedChrome = hasFeedChrome,
        )

        val reason = when (resolvedContext) {
            InstagramScreenContext.NON_DM_REEL ->
                "$matchedViewInfo feedTab=$isFeedTabSelected feedChrome=$hasFeedChrome reelsTab=$isReelsTabSelected"
            InstagramScreenContext.DM_REEL ->
                "dm_reel(legacy=$hasLegacyDmReelSignal viewer=$hasFullScreenClipsViewer reply=$hasDmReelReply recentDm=$wasRecentlyInDmChat)"
            InstagramScreenContext.DIRECT_CHAT ->
                "dm_chat"
            InstagramScreenContext.INSTAGRAM_FEED_OR_OTHER ->
                "feed_or_other(feedTab=$isFeedTabSelected feedChrome=$hasFeedChrome inlineLegacy=$hasLegacyDmReelSignal fullViewer=$hasFullScreenClipsViewer visited=$visited)"
            InstagramScreenContext.OUTSIDE_INSTAGRAM ->
                "outside"
        }

        return NodeAnalysisResult(
            context = resolvedContext,
            reelSignature = reelAuthorOrCaptionSig,
            hasScrollableReelPager = hasScrollablePager,
            isFeedTabSelected = isFeedTabSelected,
            isReelsTabSelected = isReelsTabSelected,
            matchedReason = reason,
        )
    }

    fun isSignificantScrollEvent(event: AccessibilityEvent): Boolean {
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return false
        val className = event.className?.toString()?.lowercase().orEmpty()
        val isPagerOrList = className.contains("viewpager") ||
            className.contains("recyclerview") ||
            className.contains("scrollview")
        if (!isPagerOrList) return false

        val indexChanged = event.fromIndex >= 0 &&
            event.toIndex >= 0 &&
            event.fromIndex != event.toIndex
        val deltaY = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            kotlin.math.abs(event.scrollDeltaY)
        } else {
            0
        }
        val scrolledY = event.scrollY > 0
        return indexChanged || deltaY > 40 || scrolledY
    }

    /**
     * Finds the Home Feed tab node and reports whether it is already selected,
     * so callers NEVER tap an already-selected Home tab (which refreshes the feed).
     */
    fun findInstagramHomeFeedTab(rootNode: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (rootNode == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_TRAVERSAL_NODES) {
            val node = queue.removeFirst()
            visited++
            val viewId = node.viewIdResourceName?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            if (viewId.contains("feed_tab") || (desc == "home" && node.isClickable)) {
                if (node.isClickable) return node
                var parent = node.parent
                var depth = 0
                while (parent != null && depth < 2) {
                    if (parent.isClickable) return parent
                    parent = parent.parent
                    depth++
                }
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    /**
     * Checks whether the node itself or any descendant is marked selected.
     * Prevents tapping Instagram's Home tab when the wrapper container reports isSelected=false
     * while the active child icon/tab reports isSelected=true.
     */
    fun isNodeOrDescendantSelected(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(node)
        var visited = 0
        while (queue.isNotEmpty() && visited < 40) {
            val current = queue.removeFirst()
            visited++
            if (current.isSelected && current.isVisibleToUser) return true
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }
}
