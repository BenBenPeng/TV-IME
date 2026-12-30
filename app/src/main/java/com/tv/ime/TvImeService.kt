package com.tv.ime

import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * 大屏极简电视输入法核心服务（v1.0）：
 * - 紧凑 1/3 屏高度布局 + 完整遥控器方向键接管
 * - 离线中文拼音：支持多字连续全拼动态切分 + 首字母简拼联想 + 高频影视/日常词库
 * - 独立「中文符号」与「英文符号」模式，顶部状态栏清晰标识
 * - Shift 大写锁定、菜单键语言切换与字母长按
 * - 左侧常驻局域网手机扫码跨屏输入
 */
class TvImeService : InputMethodService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var pinyinEngine: PinyinEngine
    private var httpServer: LanHttpServer? = null

    private val composing = StringBuilder()
    private var isChineseMode = false
    private var isSymbolMode = false
    private var isChineseSymbol = false

    private var isCapsLocked = false

    private var tvComposing: TextView? = null
    private var candidateRow: LinearLayout? = null
    private var candidateScroll: HorizontalScrollView? = null
    private var qrImageView: ImageView? = null
    private var tvUrlHint: TextView? = null
    private var middleGridContainer: LinearLayout? = null
    private var numberGridContainer: LinearLayout? = null
    private var actionGridContainer: LinearLayout? = null
    private var keyboardOverlay: FrameLayout? = null
    private var uppercaseButton: Button? = null
    private var uppercaseLetter: String? = null
    private var uppercaseSelected = false
    private var pendingLetter: KeySpec? = null
    private var pendingConfirmCode: Int? = null
    private var pendingLongPress: Runnable? = null

    private fun isConfirmKey(code: Int) = code == KeyEvent.KEYCODE_DPAD_CENTER ||
        code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER

    private fun isLetter(spec: KeySpec) = !isSymbolMode && !spec.isFunc &&
        spec.label.length == 1 && spec.label[0] in 'A'..'Z'

    private fun cancelPendingLetter() {
        pendingLongPress?.let { mainHandler.removeCallbacks(it) }
        pendingLongPress = null
        pendingLetter = null
        pendingConfirmCode = null
    }

    private fun dismissUppercase() {
        uppercaseButton?.let { keyboardOverlay?.removeView(it) }
        uppercaseButton = null
        uppercaseLetter = null
        uppercaseSelected = false
        updateCursorHighlight()
    }

    private fun showUppercase(spec: KeySpec) {
        if (!isLetter(spec) || isChineseMode) return
        val overlay = keyboardOverlay ?: return
        val anchor = keyButtons[curRow][curCol] ?: return
        dismissUppercase()
        uppercaseLetter = spec.label
        val overlayPosition = IntArray(2)
        val anchorPosition = IntArray(2)
        overlay.getLocationInWindow(overlayPosition)
        anchor.getLocationInWindow(anchorPosition)
        val width = maxOf(anchor.width, dp(80))
        val height = dp(32)
        val left = (anchorPosition[0] - overlayPosition[0] + (anchor.width - width) / 2)
            .coerceIn(0, maxOf(0, overlay.width - width))
        val top = (anchorPosition[1] - overlayPosition[1] - height - dp(2)).coerceAtLeast(0)
        val button = Button(this).apply {
            text = spec.label
            isAllCaps = false
            isFocusable = false
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(4), 0, dp(4), 0)
            setBackgroundResource(R.drawable.key_uppercase_popup_bg)
            elevation = dp(8).toFloat()
            layoutParams = FrameLayout.LayoutParams(width, height).apply {
                leftMargin = left
                topMargin = top
            }
            setOnClickListener { commitUppercase() }
        }
        uppercaseButton = button
        overlay.addView(button)
        updateCursorHighlight()
    }

    private fun commitUppercase() {
        val letter = uppercaseLetter ?: return
        dismissUppercase()
        if (composing.isNotEmpty()) commitFullText(composing.toString())
        currentInputConnection?.commitText(letter, 1)
    }

    private fun startLetterPress(spec: KeySpec, keyCode: Int) {
        cancelPendingLetter()
        pendingLetter = spec
        pendingConfirmCode = keyCode
        val task = Runnable {
            if (pendingLetter == spec && isInputViewShown) {
                // Retain the key code until key-up, but suppress the lowercase input.
                pendingLetter = null
                showUppercase(spec)
            }
        }
        pendingLongPress = task
        mainHandler.postDelayed(task, ViewConfiguration.getLongPressTimeout().toLong())
    }

    private fun switchLanguageFromMenu() {
        cancelPendingLetter()
        dismissUppercase()
        // Existing Chinese/English punctuation layers are full-/half-width modes.
        handleKeyPress(KeySpec("", isFunc = true,
            action = if (isSymbolMode) "SYM_LANG" else "LANG"))
        updateCursorHighlight()
    }

    // 统一二维按键网格（4 行 × 12 列：0..2 为数字区，3..10 为字母区，11 为功能区）
    private val keyButtons = Array(4) { arrayOfNulls<Button>(12) }
    private val keySpecs = Array(4) { arrayOfNulls<KeySpec>(12) }
    private var curRow = 0
    private var curCol = 3

    // 顶部候选词栏虚拟光标
    private val candButtons = ArrayList<Button>()
    private val candItems = ArrayList<PinyinEngine.Candidate>()
    private var inCandidateBar = false
    private var curCandIndex = 0

    override fun onCreate() {
        super.onCreate()
        pinyinEngine = PinyinEngine(this)
        httpServer = LanHttpServer(
            port = LanHttpServer.DEFAULT_PORT,
            onCommitText = { text ->
                mainHandler.post { commitRemoteText(text) }
            },
            onAction = { action ->
                mainHandler.post { handleRemoteAction(action) }
            }
        ).also { it.start() }
    }

    override fun onDestroy() {
        cancelPendingLetter()
        dismissUppercase()
        httpServer?.stop()
        httpServer = null
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#EE0F172A"))
            setPadding(dp(56), dp(8), dp(56), dp(12))
        }

        // 1. 顶部紧凑栏：状态/拼音编码 + 候选词条（高 34dp）
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(34)
            ).apply { bottomMargin = dp(6) }
        }

        tvComposing = TextView(this).apply {
            setTextColor(Color.parseColor("#60A5FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, dp(12), 0)
            text = getString(if (isChineseMode) R.string.mode_cn_pinyin else R.string.mode_en)
        }
        topBar.addView(tvComposing)

        candidateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidateScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            addView(candidateRow)
        }
        topBar.addView(candidateScroll)
        root.addView(topBar)

        // 2. 主体三栏：总高约 156dp（4 行 × 36dp + 3 × 4dp 间距）
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        body.addView(buildQrCard())
        body.addView(buildNumberKeypad())
        body.addView(buildMiddleKeyboard())
        body.addView(buildActionKeypad())
        renderMiddleKeys()

        root.addView(body)
        val overlay = FrameLayout(this).apply {
            addView(root, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        keyboardOverlay = overlay
        refreshQrCode()
        updateCursorHighlight()
        return overlay
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        cancelPendingLetter()
        dismissUppercase()
        inCandidateBar = false
        curRow = 0
        curCol = 3
        // Start each new input session in English lowercase; preserve mode on editor restarts.
        if (!restarting) {
            isChineseMode = false
            isChineseSymbol = false
            isSymbolMode = false
            isCapsLocked = false
            renderMiddleKeys()
        }
        clearComposing()
        refreshQrCode()
        updateCursorHighlight()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelPendingLetter()
        dismissUppercase()
        clearComposing()
        super.onFinishInputView(finishingInput)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!isInputViewShown) {
            return super.onKeyDown(keyCode, event)
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.repeatCount == 0) switchLanguageFromMenu()
            return true
        }
        if (uppercaseLetter != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    uppercaseSelected = true
                    updateCursorHighlight()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_BACK -> {
                    dismissUppercase()
                    return true
                }
            }
            if (isConfirmKey(keyCode)) {
                // The original held confirm must be released before selecting.
                if (event.repeatCount == 0 && pendingConfirmCode == null) {
                    if (uppercaseSelected) commitUppercase() else dismissUppercase()
                }
                return true
            }
        }
        if (isConfirmKey(keyCode)) {
            if (pendingConfirmCode != null) return true
            val spec = if (!inCandidateBar) keySpecs[curRow][curCol] else null
            if (spec != null && isLetter(spec)) {
                if (event.repeatCount == 0) {
                    if (isChineseMode) handleKeyPress(spec) else startLetterPress(spec, keyCode)
                }
                return true
            }
            // Shift is a toggle, not a repeatable key.
            if (spec?.action == "SHIFT" && event.repeatCount > 0) return true
            // Non-letter keys retain their existing immediate activation.
            activateCurrent()
            return true
        }
        if (pendingConfirmCode != null) cancelPendingLetter()
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                moveUp()
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                moveDown()
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveLeft()
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveRight()
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                deleteOneChar()
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                when {
                    composing.isNotEmpty() -> deleteOneChar()
                    isSymbolMode -> {
                        isSymbolMode = false
                        renderMiddleKeys()
                        updateTopBar()
                    }
                    else -> requestHideSelf(0)
                }
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (!isInputViewShown) {
            return super.onKeyUp(keyCode, event)
        }
        if (isConfirmKey(keyCode) && pendingConfirmCode == keyCode) {
            val spec = pendingLetter
            cancelPendingLetter()
            if (!event.isCanceled && spec != null) handleKeyPress(spec)
            return true
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_BACK -> true
            else -> super.onKeyUp(keyCode, event)
        }
    }

    private fun moveUp() {
        if (inCandidateBar) return
        if (curRow > 0) {
            curRow = if (curCol == 11 && curRow == 3) 1 else curRow - 1
        } else if (candButtons.isNotEmpty()) {
            inCandidateBar = true
            curCandIndex = curCandIndex.coerceIn(0, candButtons.lastIndex)
        }
        updateCursorHighlight()
    }

    private fun moveDown() {
        if (inCandidateBar) {
            inCandidateBar = false
            curRow = 0
        } else if (curRow < 3 && !(curCol == 11 && curRow == 2)) {
            curRow++
        }
        updateCursorHighlight()
    }

    private fun moveLeft() {
        if (inCandidateBar) {
            if (curCandIndex > 0) curCandIndex--
        } else {
            curCol = if (curCol > 0) curCol - 1 else 11
        }
        updateCursorHighlight()
    }

    private fun moveRight() {
        if (inCandidateBar) {
            if (curCandIndex < candButtons.lastIndex) curCandIndex++
        } else {
            curCol = if (curCol < 11) curCol + 1 else 0
        }
        updateCursorHighlight()
    }

    private fun activateCurrent() {
        if (inCandidateBar) {
            val item = candItems.getOrNull(curCandIndex) ?: return
            commitCandidate(item)
            return
        }
        val spec = keySpecs[curRow][curCol] ?: return
        handleKeyPress(spec)
    }

    private fun updateCursorHighlight() {
        for (r in 0 until 4) {
            for (c in 0 until 12) {
                keyButtons[r][c]?.isSelected = (!inCandidateBar && !uppercaseSelected && c == curCol &&
                    (r == curRow || (c == 11 && r >= 2 && curRow >= 2)))
            }
        }
        uppercaseButton?.isSelected = uppercaseSelected
        for (i in candButtons.indices) {
            val selected = (inCandidateBar && i == curCandIndex)
            candButtons[i].isSelected = selected
            if (selected) {
                val target = candButtons[i]
                candidateScroll?.post {
                    val scrollX = (target.left - dp(40)).coerceAtLeast(0)
                    candidateScroll?.smoothScrollTo(scrollX, 0)
                }
            }
        }
    }

    private fun buildQrCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.card_bg)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(132), dp(156)).apply {
                rightMargin = dp(12)
            }
        }

        val title = TextView(this).apply {
            text = getString(R.string.qr_title)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        card.addView(title)

        qrImageView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(98), dp(98)).apply {
                topMargin = dp(4)
                bottomMargin = dp(4)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        card.addView(qrImageView)

        tvUrlHint = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            gravity = Gravity.CENTER
            text = getString(R.string.qr_subtitle)
        }
        card.addView(tvUrlHint)

        return card
    }

    private fun buildNumberKeypad(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3f).apply {
            rightMargin = dp(18)
        }
        numberGridContainer = this
    }

    private fun buildMiddleKeyboard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 8f)
        middleGridContainer = this
    }

    private fun buildActionKeypad(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, dp(156), 1f)
        actionGridContainer = this
    }

    private fun func(label: String, action: String) = KeySpec(label, true, action)

    private fun renderMiddleKeys() {
        val numbers = numberGridContainer ?: return
        val middle = middleGridContainer ?: return
        val actions = actionGridContainer ?: return
        numbers.removeAllViews()
        middle.removeAllViews()
        actions.removeAllViews()
        val chinesePunctuation = if (isSymbolMode) isChineseSymbol else isChineseMode
        val numberRows = listOf(
            listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"),
            if (chinesePunctuation) listOf("，", "0", "。") else listOf(".", "0", "@")
        ).map { row -> row.map { KeySpec(it) } }
        val left = func("←", "LEFT")
        val right = func("→", "RIGHT")
        val rows = when {
            !isSymbolMode -> listOf(
                "ABCDEFG".map { KeySpec(it.toString()) } + if (isChineseMode) func("清除", "CLEAR") else func("⇧", "SHIFT"),
                "HIJKLMN".map { KeySpec(it.toString()) } + func("中/英", "LANG"),
                "OPQRSTU".map { KeySpec(it.toString()) } + func("符号", "SYM"),
                "VWXYZ".map { KeySpec(it.toString()) } + listOf(left, right, func("␣", "SPACE"))
            )
            isChineseSymbol -> listOf(
                listOf("！", "？", "（", "）", "—", "；", "：", "·").map { KeySpec(it) },
                listOf("《", "》", "【", "】", "“", "”", "～").map { KeySpec(it) } + func("全/半", "SYM_LANG"),
                listOf("‘", "’", "＋", "－", "×", "÷", "|").map { KeySpec(it) } + func("返回", "SYM"),
                listOf("\\", "/", "、", "#", "……", "￥").map { KeySpec(it) } + listOf(left, right)
            )
            else -> listOf(
                listOf("~", "!", "#", "$", "^", "%", "&", "`").map { KeySpec(it) },
                listOf("?", "(", ")", "_", "+", "=", "*").map { KeySpec(it) } + func("全/半", "SYM_LANG"),
                listOf(";", ":", "'", "\"", "-", "<", ">").map { KeySpec(it) } + func("返回", "SYM"),
                listOf(",", ".", "[", "]", "/", "\\").map { KeySpec(it) } + listOf(left, right)
            )
        }

        fun renderRows(container: LinearLayout, specs: List<List<KeySpec>>, offset: Int) {
            for ((r, row) in specs.withIndex()) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)).apply {
                        if (r > 0) topMargin = dp(4)
                    }
                }
                row.forEachIndexed { i, spec -> rowLayout.addView(makeGridKey(spec, r, offset + i)) }
                container.addView(rowLayout)
            }
        }
        renderRows(numbers, numberRows, 0)
        renderRows(middle, rows, 3)
        // Rightmost column: hide, delete, and a single two-row Enter button.
        listOf(func("收起", "HIDE"), func("删除", "BS"), func("确定", "ENTER")).forEachIndexed { r, spec ->
            val button = makeGridKey(spec, r, 11)
            button.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(if (r == 2) 76 else 36)).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
                if (r > 0) topMargin = dp(4)
            }
            actions.addView(button)
            if (r == 2) {
                keyButtons[3][11] = button
                keySpecs[3][11] = spec
            }
        }
        updateCursorHighlight()
    }

    private fun makeGridKey(spec: KeySpec, row: Int, col: Int): Button {
        val label = if (isLetter(spec) && !isChineseMode && !isCapsLocked) spec.label.lowercase(Locale.ROOT) else spec.label
        val button = createKeyButton(label, spec.isFunc) {
            inCandidateBar = false
            curRow = row
            curCol = col
            updateCursorHighlight()
            handleKeyPress(spec)
        }
        if (isLetter(spec) && !isChineseMode) {
            button.setOnLongClickListener {
                inCandidateBar = false
                curRow = row
                curCol = col
                showUppercase(spec)
                true
            }
        }
        if (spec.action == "LANG" || spec.action == "SYM_LANG") {
            val firstActive = if (spec.action == "LANG") isChineseMode else isChineseSymbol
            val active = if (firstActive) 0 else 2
            // Match the two-character Chinese function keys (e.g. 符号).
            // Highlight the active mode by color only; both characters keep the same size.
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            button.text = SpannableString(label).apply {
                setSpan(ForegroundColorSpan(Color.parseColor("#FDE047")), active, active + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (spec.action == "SHIFT") {
            val icon = getDrawable(R.drawable.key_shift_solid)?.mutate()
            if (icon != null) {
                val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics).toInt()
                icon.setBounds(0, 0, size, size)
                icon.setTint(if (isCapsLocked) Color.parseColor("#FDE047") else Color.WHITE)
                button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                button.contentDescription = getString(R.string.mode_caps)
                button.text = SpannableString("\uFFFC").apply {
                    setSpan(ImageSpan(icon, ImageSpan.ALIGN_BOTTOM), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        keyButtons[row][col] = button
        keySpecs[row][col] = spec
        return button
    }

    private fun createKeyButton(label: String, isFunc: Boolean, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            val baseSize = if (label.length >= 3) 11f else 14f
            // Keep Chinese function text unchanged; enlarge letter, number and symbol keycaps.
            val hasChineseText = label.any { it in '\u4E00'..'\u9FFF' }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (hasChineseText) baseSize else baseSize + 4f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundResource(if (isFunc) R.drawable.key_func_bg else R.drawable.key_bg)
            isFocusable = false
            setPadding(dp(1), 0, dp(1), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun handleKeyPress(spec: KeySpec) {
        if (uppercaseLetter != null) dismissUppercase()
        when (spec.action) {
            "SHIFT" -> {
                if (composing.isNotEmpty()) commitFullText(composing.toString())
                isCapsLocked = !isCapsLocked
                renderMiddleKeys()
                updateTopBar()
            }
            "BS" -> deleteOneChar()
            "ENTER" -> {
                if (composing.isNotEmpty()) {
                    val top = pinyinEngine.query(composing.toString(), 1).firstOrNull()
                    if (top != null) commitCandidate(top) else commitFullText(composing.toString())
                } else {
                    performEnterAction()
                }
            }
            "CLEAR" -> {
                clearComposing()
                clearEditorText()
            }
            "HIDE" -> {
                requestHideSelf(0)
            }
            "LANG" -> {
                if (composing.isNotEmpty()) {
                    commitFullText(composing.toString())
                }
                isChineseMode = !isChineseMode
                isCapsLocked = false
                renderMiddleKeys()
                updateTopBar()
            }
            "SYM" -> {
                if (!isSymbolMode) {
                    isChineseSymbol = isChineseMode
                }
                isSymbolMode = !isSymbolMode
                renderMiddleKeys()
                updateTopBar()
            }
            "SYM_LANG" -> {
                isChineseSymbol = !isChineseSymbol
                renderMiddleKeys()
                updateTopBar()
            }
            "SPACE" -> {
                if (composing.isNotEmpty()) {
                    val top = pinyinEngine.query(composing.toString(), 1).firstOrNull()
                    if (top != null) commitCandidate(top) else commitFullText(composing.toString())
                } else {
                    currentInputConnection?.commitText(" ", 1)
                }
            }
            "LEFT" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
            "RIGHT" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
            else -> {
                val ch = spec.label
                if (isChineseMode && !isCapsLocked && isLetter(spec)) {
                    composing.append(ch[0].lowercaseChar())
                    updateTopBar()
                } else {
                    if (composing.isNotEmpty()) {
                        commitFullText(composing.toString())
                    }
                    val out = if (isLetter(spec) && !isCapsLocked) ch.lowercase(Locale.ROOT) else ch
                    currentInputConnection?.commitText(out, 1)
                }
            }
        }
    }

    private fun deleteOneChar() {
        if (composing.isNotEmpty()) {
            composing.deleteCharAt(composing.length - 1)
            if (composing.isEmpty()) inCandidateBar = false
            updateTopBar()
            updateCursorHighlight()
        } else {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
    }

    private fun clearComposing() {
        composing.setLength(0)
        inCandidateBar = false
        curCandIndex = 0
        updateTopBar()
    }

    /** 提交候选词并按消费长度裁剪剩余拼音，支持多字连续批量拼字 */
    private fun commitCandidate(item: PinyinEngine.Candidate) {
        currentInputConnection?.commitText(item.text, 1)
        val consumed = item.consumedLen.coerceIn(0, composing.length)
        composing.delete(0, consumed)
        if (composing.isEmpty()) {
            inCandidateBar = false
            curCandIndex = 0
        } else {
            curCandIndex = 0
        }
        updateTopBar()
        updateCursorHighlight()
    }

    private fun commitFullText(text: String) {
        currentInputConnection?.commitText(text, 1)
        composing.setLength(0)
        inCandidateBar = false
        curCandIndex = 0
        updateTopBar()
        updateCursorHighlight()
    }

    private fun commitRemoteText(text: String) {
        clearComposing()
        currentInputConnection?.commitText(text, 1)
    }

    private fun handleRemoteAction(action: String) {
        when (action) {
            "backspace" -> deleteOneChar()
            "clear" -> {
                clearComposing()
                clearEditorText()
            }
            "enter" -> {
                clearComposing()
                performEnterAction()
            }
            "hide" -> requestHideSelf(0)
        }
    }

    private fun clearEditorText() {
        val ic = currentInputConnection ?: return
        if (ic.performContextMenuAction(android.R.id.selectAll)) {
            ic.commitText("", 1)
            return
        }
        val before = ic.getTextBeforeCursor(500, 0)?.length ?: 0
        val after = ic.getTextAfterCursor(500, 0)?.length ?: 0
        if (before > 0 || after > 0) {
            ic.deleteSurroundingText(before, after)
        }
    }

    private fun performEnterAction() {
        val ic = currentInputConnection ?: return
        val opts = currentInputEditorInfo?.imeOptions ?: 0
        val actionId = opts and EditorInfo.IME_MASK_ACTION
        if (actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(actionId)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun updateTopBar() {
        val row = candidateRow ?: return
        row.removeAllViews()
        candButtons.clear()
        candItems.clear()

        if (composing.isEmpty()) {
            tvComposing?.text = getString(
                when {
                    isSymbolMode && isChineseSymbol -> R.string.mode_cn_sym
                    isSymbolMode && !isChineseSymbol -> R.string.mode_en_sym
                    isCapsLocked -> R.string.mode_caps
                    isChineseMode -> R.string.mode_cn_pinyin
                    else -> R.string.mode_en
                }
            )
            val hintText = getString(
                when {
                    isSymbolMode && isChineseSymbol -> R.string.hint_cn_sym
                    isSymbolMode && !isChineseSymbol -> R.string.hint_en_sym
                    else -> R.string.hint_default
                }
            )
            val hint = TextView(this).apply {
                text = hintText
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            row.addView(hint)
            return
        }

        val py = composing.toString()
        tvComposing?.text = pinyinEngine.formatComposing(py)
        val candidates = pinyinEngine.query(py, 28)
        for (item in candidates) {
            val btn = Button(this).apply {
                text = item.text
                isAllCaps = false
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setBackgroundResource(R.drawable.cand_bg)
                isFocusable = false
                minWidth = dp(40)
                setPadding(dp(10), 0, dp(10), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(30)
                ).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    commitCandidate(item)
                }
            }
            candButtons.add(btn)
            candItems.add(item)
            row.addView(btn)
        }
        curCandIndex = 0
        candidateScroll?.scrollTo(0, 0)
    }

    private fun refreshQrCode() {
        val ip = QrCodeUtil.getLocalIpAddress()
        val url = "http://$ip:${LanHttpServer.DEFAULT_PORT}"
        tvUrlHint?.text = "$ip:${LanHttpServer.DEFAULT_PORT}"
        qrImageView?.setImageBitmap(QrCodeUtil.generateQrBitmap(url, 220))
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private data class KeySpec(
        val label: String,
        val isFunc: Boolean = false,
        val action: String? = null
    )
}
