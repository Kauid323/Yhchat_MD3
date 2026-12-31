package com.yhchat.canary.ui.components

import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.content.res.Resources
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus

/**
 * 自定义SelectionContainer，支持在文本选择菜单中添加额外操作
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageSelectionContainer(
    onQuote: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onPlusOne: (() -> Unit)? = null,
    onForward: (() -> Unit)? = null,
    onMultiSelect: (() -> Unit)? = null,
    onCopyAll: (() -> Unit)? = null,
    onFreeCopy: (() -> Unit)? = null,
    onTranslate: (() -> Unit)? = null,
    onFavorite: (() -> Unit)? = null,
    onOpenInInternalBrowser: (() -> Unit)? = null,
    onExternalShare: ((String?) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val defaultToolbar = LocalTextToolbar.current
    
    val customToolbar = remember(
        view,
        defaultToolbar,
        onQuote,
        onEdit,
        onDelete,
        onPlusOne,
        onForward,
        onMultiSelect,
        onCopyAll,
        onFreeCopy,
        onTranslate,
        onFavorite,
        onOpenInInternalBrowser,
        onExternalShare
    ) {
        CustomTextToolbar(
            view = view,
            defaultToolbar = defaultToolbar,
            onQuote = onQuote,
            onEdit = onEdit,
            onDelete = onDelete,
            onPlusOne = onPlusOne,
            onForward = onForward,
            onMultiSelect = onMultiSelect,
            onCopyAll = onCopyAll,
            onFreeCopy = onFreeCopy,
            onTranslate = onTranslate,
            onFavorite = onFavorite,
            onOpenInInternalBrowser = onOpenInInternalBrowser,
            onExternalShare = onExternalShare
        )
    }
    
    val customMenuModifier = remember(onQuote, onEdit, onDelete, onPlusOne, onForward, onMultiSelect, onCopyAll, onFreeCopy, onTranslate, onFavorite, onOpenInInternalBrowser, onExternalShare) {
        Modifier.appendTextContextMenuComponents {
            onCopyAll?.let { action ->
                item(
                    key = MENU_ITEM_COPY_ALL,
                    label = "复制全部",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onFreeCopy?.let { action ->
                item(
                    key = MENU_ITEM_FREE_COPY,
                    label = "自由复制",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onTranslate?.let { action ->
                item(key = MENU_ITEM_TRANSLATE, label = "翻译整条消息", leadingIcon = Resources.ID_NULL) {
                    action()
                    close()
                }
            }
            onQuote?.let { action ->
                item(
                    key = MENU_ITEM_QUOTE,
                    label = "引用",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onPlusOne?.let { action ->
                item(
                    key = MENU_ITEM_PLUS_ONE,
                    label = "+1",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onEdit?.let { action ->
                item(
                    key = MENU_ITEM_EDIT,
                    label = "编辑",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onForward?.let { action ->
                item(
                    key = MENU_ITEM_FORWARD,
                    label = "转发",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onExternalShare?.let { action ->
                item(
                    key = MENU_ITEM_EXTERNAL_SHARE,
                    label = "外部分享",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action(null)
                    close()
                }
            }
            onFavorite?.let { action ->
                item(
                    key = MENU_ITEM_FAVORITE,
                    label = "收藏",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onMultiSelect?.let { action ->
                item(
                    key = MENU_ITEM_MULTI_SELECT,
                    label = "多选",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onOpenInInternalBrowser?.let { action ->
                item(
                    key = MENU_ITEM_OPEN_IN_INTERNAL_BROWSER,
                    label = "在内置浏览器中打开",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
            onDelete?.let { action ->
                item(
                    key = MENU_ITEM_DELETE,
                    label = "撤回",
                    leadingIcon = Resources.ID_NULL,
                ) {
                    action()
                    close()
                }
            }
        }
    }

    CompositionLocalProvider(LocalTextToolbar provides customToolbar) {
        Box(modifier = customMenuModifier) {
            SelectionContainer {
                content()
            }
        }
    }
}

private const val MENU_ITEM_QUOTE = 1001
private const val MENU_ITEM_PLUS_ONE = 1002
private const val MENU_ITEM_EDIT = 1003
private const val MENU_ITEM_FORWARD = 1004
private const val MENU_ITEM_MULTI_SELECT = 1005
private const val MENU_ITEM_DELETE = 1006
private const val MENU_ITEM_OPEN_IN_INTERNAL_BROWSER = 1007
private const val MENU_ITEM_COPY_ALL = 1008
private const val MENU_ITEM_FREE_COPY = 1009
private const val MENU_ITEM_FAVORITE = 1010
private const val MENU_ITEM_ADD_EXPRESSION = 1011
private const val MENU_ITEM_BLOCK_USER = 1012
private const val MENU_ITEM_SAVE_AUDIO = 1013
private const val MENU_ITEM_SPEECH_TO_TEXT = 1014
private const val MENU_ITEM_EXTERNAL_SHARE = 1015
private const val MENU_ITEM_TRANSLATE = 1016

/**
 * 非文本消息没有可选择文本，不能触发 SelectionContainer。
 * 这个 launcher 复用同一套 ActionMode 菜单，让图片/文件/语音/视频等消息也能显示自定义操作容器。
 */
@Composable
fun rememberMessageActionMenuLauncher(
    enabled: Boolean = true,
    onQuote: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onPlusOne: (() -> Unit)? = null,
    onForward: (() -> Unit)? = null,
    onMultiSelect: (() -> Unit)? = null,
    onCopyAll: (() -> Unit)? = null,
    onFreeCopy: (() -> Unit)? = null,
    onTranslate: (() -> Unit)? = null,
    onFavorite: (() -> Unit)? = null,
    onOpenInInternalBrowser: (() -> Unit)? = null,
    onAddExpression: (() -> Unit)? = null,
    onBlockUser: (() -> Unit)? = null,
    onSaveAudio: (() -> Unit)? = null,
    onSpeechToText: (() -> Unit)? = null,
    onExternalShare: (() -> Unit)? = null
): () -> Unit {
    val view = LocalView.current
    val callbacks = remember(
        onQuote,
        onEdit,
        onDelete,
        onPlusOne,
        onForward,
        onMultiSelect,
        onCopyAll,
        onFreeCopy,
        onTranslate,
        onFavorite,
        onOpenInInternalBrowser,
        onAddExpression,
        onBlockUser,
        onSaveAudio,
        onSpeechToText,
        onExternalShare
    ) {
        MessageActionCallbacks(
            onQuote = onQuote,
            onEdit = onEdit,
            onDelete = onDelete,
            onPlusOne = onPlusOne,
            onForward = onForward,
            onMultiSelect = onMultiSelect,
            onCopyAll = onCopyAll,
            onFreeCopy = onFreeCopy,
            onTranslate = onTranslate,
            onFavorite = onFavorite,
            onOpenInInternalBrowser = onOpenInInternalBrowser,
            onAddExpression = onAddExpression,
            onBlockUser = onBlockUser,
            onSaveAudio = onSaveAudio,
            onSpeechToText = onSpeechToText,
            onExternalShare = onExternalShare
        )
    }

    return remember(view, enabled, callbacks) {
        {
            if (enabled && callbacks.hasAnyAction()) {
                showMessageActionMode(view, callbacks)
            }
        }
    }
}

private data class MessageActionCallbacks(
    val onQuote: (() -> Unit)?,
    val onEdit: (() -> Unit)?,
    val onDelete: (() -> Unit)?,
    val onPlusOne: (() -> Unit)?,
    val onForward: (() -> Unit)?,
    val onMultiSelect: (() -> Unit)?,
    val onCopyAll: (() -> Unit)?,
    val onFreeCopy: (() -> Unit)?,
    val onTranslate: (() -> Unit)?,
    val onFavorite: (() -> Unit)?,
    val onOpenInInternalBrowser: (() -> Unit)?,
    val onAddExpression: (() -> Unit)?,
    val onBlockUser: (() -> Unit)?,
    val onSaveAudio: (() -> Unit)?,
    val onSpeechToText: (() -> Unit)?,
    val onExternalShare: (() -> Unit)?
) {
    fun hasAnyAction(): Boolean {
        return listOf(
            onQuote,
            onEdit,
            onDelete,
            onPlusOne,
            onForward,
            onMultiSelect,
            onCopyAll,
            onFreeCopy,
            onTranslate,
            onFavorite,
            onOpenInInternalBrowser,
            onAddExpression,
            onBlockUser,
            onSaveAudio,
            onSpeechToText,
            onExternalShare
        ).any { it != null }
    }
}

private fun showMessageActionMode(
    view: View,
    callbacks: MessageActionCallbacks
) {
    view.startActionMode(object : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            callbacks.onCopyAll?.let { menu.add(0, MENU_ITEM_COPY_ALL, 1, "复制全部") }
            callbacks.onFreeCopy?.let { menu.add(0, MENU_ITEM_FREE_COPY, 2, "自由复制") }
            callbacks.onTranslate?.let { menu.add(0, MENU_ITEM_TRANSLATE, 3, "翻译") }
            callbacks.onQuote?.let { menu.add(0, MENU_ITEM_QUOTE, 3, "引用") }
            callbacks.onPlusOne?.let { menu.add(0, MENU_ITEM_PLUS_ONE, 4, "+1") }
            callbacks.onEdit?.let { menu.add(0, MENU_ITEM_EDIT, 5, "编辑") }
            callbacks.onForward?.let { menu.add(0, MENU_ITEM_FORWARD, 6, "转发") }
            callbacks.onFavorite?.let { menu.add(0, MENU_ITEM_FAVORITE, 7, "收藏") }
            callbacks.onMultiSelect?.let { menu.add(0, MENU_ITEM_MULTI_SELECT, 8, "多选") }
            callbacks.onOpenInInternalBrowser?.let { menu.add(0, MENU_ITEM_OPEN_IN_INTERNAL_BROWSER, 9, "在内置浏览器中打开") }
            callbacks.onAddExpression?.let { menu.add(0, MENU_ITEM_ADD_EXPRESSION, 10, "添加表情") }
            callbacks.onSaveAudio?.let { menu.add(0, MENU_ITEM_SAVE_AUDIO, 11, "保存语音") }
            callbacks.onSpeechToText?.let { menu.add(0, MENU_ITEM_SPEECH_TO_TEXT, 12, "语音转文字") }
            callbacks.onExternalShare?.let { menu.add(0, MENU_ITEM_EXTERNAL_SHARE, 13, "外部分享") }
            callbacks.onBlockUser?.let { menu.add(0, MENU_ITEM_BLOCK_USER, 14, "屏蔽用户") }
            callbacks.onDelete?.let { menu.add(0, MENU_ITEM_DELETE, 15, "撤回") }
            return menu.size() > 0
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            val handled = when (item.itemId) {
                MENU_ITEM_COPY_ALL -> callbacks.onCopyAll
                MENU_ITEM_FREE_COPY -> callbacks.onFreeCopy
                MENU_ITEM_TRANSLATE -> callbacks.onTranslate
                MENU_ITEM_QUOTE -> callbacks.onQuote
                MENU_ITEM_PLUS_ONE -> callbacks.onPlusOne
                MENU_ITEM_EDIT -> callbacks.onEdit
                MENU_ITEM_FORWARD -> callbacks.onForward
                MENU_ITEM_FAVORITE -> callbacks.onFavorite
                MENU_ITEM_MULTI_SELECT -> callbacks.onMultiSelect
                MENU_ITEM_OPEN_IN_INTERNAL_BROWSER -> callbacks.onOpenInInternalBrowser
                MENU_ITEM_ADD_EXPRESSION -> callbacks.onAddExpression
                MENU_ITEM_BLOCK_USER -> callbacks.onBlockUser
                MENU_ITEM_SAVE_AUDIO -> callbacks.onSaveAudio
                MENU_ITEM_SPEECH_TO_TEXT -> callbacks.onSpeechToText
                MENU_ITEM_EXTERNAL_SHARE -> callbacks.onExternalShare
                MENU_ITEM_DELETE -> callbacks.onDelete
                else -> null
            }
            handled?.invoke() ?: return false
            mode.finish()
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) = Unit

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
            val centerX = (view.width / 2).coerceAtLeast(1)
            val centerY = (view.height / 2).coerceAtLeast(1)
            outRect.set(centerX - 1, centerY - 1, centerX + 1, centerY + 1)
        }
    }, ActionMode.TYPE_FLOATING)
}

/**
 * 自定义文本工具栏
 */
private class CustomTextToolbar(
    private val view: View,
    private val defaultToolbar: TextToolbar,
    private val onQuote: (() -> Unit)?,
    private val onEdit: (() -> Unit)?,
    private val onDelete: (() -> Unit)?,
    private val onPlusOne: (() -> Unit)?,
    private val onForward: (() -> Unit)?,
    private val onMultiSelect: (() -> Unit)?,
    private val onCopyAll: (() -> Unit)?,
    private val onFreeCopy: (() -> Unit)?,
    private val onTranslate: (() -> Unit)?,
    private val onFavorite: (() -> Unit)?,
    private val onOpenInInternalBrowser: (() -> Unit)?,
    private val onExternalShare: ((String?) -> Unit)?
) : TextToolbar {
    
    private var actionMode: ActionMode? = null
    private var copyCallback: (() -> Unit)? = null
    private var selectAllCallback: (() -> Unit)? = null
    // 保存选区矩形，用于浮动工具栏定位
    private var selectionRect: Rect = Rect.Zero
    
    override val status: TextToolbarStatus
        get() = if (actionMode != null) TextToolbarStatus.Shown else TextToolbarStatus.Hidden
    
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        // 保存系统回调和选区位置
        copyCallback = onCopyRequested
        selectAllCallback = onSelectAllRequested
        selectionRect = rect

        // 如果已有ActionMode，刷新位置即可
        actionMode?.let {
            it.invalidateContentRect()
            return
        }
        
        // 使用Callback2以支持onGetContentRect，让浮动工具栏定位在选中文本附近
        actionMode = view.startActionMode(object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                // 添加系统操作
                onCopyRequested?.let {
                    menu.add(0, android.R.id.copy, 0, "复制")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                }
                
                onSelectAllRequested?.let {
                    menu.add(0, android.R.id.selectAll, 1, "全选")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }

                // 补齐：复制全部 / 自由复制（对应上下文弹窗能力）
                onCopyAll?.let {
                    menu.add(0, MENU_ITEM_COPY_ALL, 2, "复制全部")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                }
                onFreeCopy?.let {
                    menu.add(0, MENU_ITEM_FREE_COPY, 3, "自由复制")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                }
                
                // 添加自定义操作
                onTranslate?.let {
                    menu.add(0, MENU_ITEM_TRANSLATE, 4, "翻译整条消息")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                onQuote?.let {
                    menu.add(0, MENU_ITEM_QUOTE, 10, "引用")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                
                onPlusOne?.let {
                    menu.add(0, MENU_ITEM_PLUS_ONE, 11, "+1")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                
                onEdit?.let {
                    menu.add(0, MENU_ITEM_EDIT, 12, "编辑")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                
                onForward?.let {
                    menu.add(0, MENU_ITEM_FORWARD, 13, "转发")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }

                onFavorite?.let {
                    menu.add(0, MENU_ITEM_FAVORITE, 14, "收藏")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                
                onMultiSelect?.let {
                    menu.add(0, MENU_ITEM_MULTI_SELECT, 15, "多选")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }

                onExternalShare?.let {
                    menu.add(0, MENU_ITEM_EXTERNAL_SHARE, 16, "外部分享")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }

                onOpenInInternalBrowser?.let {
                    menu.add(0, MENU_ITEM_OPEN_IN_INTERNAL_BROWSER, 17, "在内置浏览器中打开")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                }
                
                onDelete?.let {
                    menu.add(0, MENU_ITEM_DELETE, 18, "撤回")
                        .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                }
                
                return true
            }
            
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false
            
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                return when (item.itemId) {
                    android.R.id.copy -> {
                        copyCallback?.invoke()
                        mode.finish()
                        true
                    }
                    android.R.id.selectAll -> {
                        selectAllCallback?.invoke()
                        false // 不关闭菜单
                    }
                    MENU_ITEM_COPY_ALL -> {
                        onCopyAll?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_FREE_COPY -> {
                        onFreeCopy?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_TRANSLATE -> {
                        onTranslate?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_QUOTE -> {
                        onQuote?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_PLUS_ONE -> {
                        onPlusOne?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_EDIT -> {
                        onEdit?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_FORWARD -> {
                        onForward?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_FAVORITE -> {
                        onFavorite?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_MULTI_SELECT -> {
                        onMultiSelect?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_OPEN_IN_INTERNAL_BROWSER -> {
                        onOpenInInternalBrowser?.invoke()
                        mode.finish()
                        true
                    }
                    MENU_ITEM_EXTERNAL_SHARE -> {
                        copyCallback?.invoke()
                        val clipboard = view.context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        onExternalShare?.invoke(clipboard?.primaryClip?.getItemAt(0)?.coerceToText(view.context)?.toString())
                        mode.finish()
                        true
                    }
                    MENU_ITEM_DELETE -> {
                        onDelete?.invoke()
                        mode.finish()
                        true
                    }
                    else -> false
                }
            }
            
            override fun onDestroyActionMode(mode: ActionMode) {
                actionMode = null
                copyCallback = null
                selectAllCallback = null
            }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
                // 将Compose的选区矩形传给系统，让浮动工具栏定位在选中文本上方
                outRect.set(
                    selectionRect.left.toInt(),
                    selectionRect.top.toInt(),
                    selectionRect.right.toInt(),
                    selectionRect.bottom.toInt()
                )
            }
        }, ActionMode.TYPE_FLOATING)
    }
    
    override fun hide() {
        actionMode?.finish()
        actionMode = null
    }
    
}
