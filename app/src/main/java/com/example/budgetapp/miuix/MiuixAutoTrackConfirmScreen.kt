package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.ui.AutoTrackConfirmState
import com.example.budgetapp.ui.PhotoActionActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.CurrencyUtils
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.vector.SampleFilter
import com.example.budgetapp.ui.MinimizedAutoTrackHandle
import com.google.android.accessibility.selecttospeak.SelectToSpeakService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Camera1
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Image as MiuixImageIcon
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val HyperOsEase = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

@Stable
class MiuixAutoTrackController {
    var currentPage by mutableIntStateOf(0)
    var isCatSearchOpen by mutableStateOf(false)
    var isAssetSearchOpen by mutableStateOf(false)
    var onMinimizeRequest: (() -> Unit)? = null

    fun handleBack(): Boolean {
        if (currentPage == 1 && isCatSearchOpen) {
            isCatSearchOpen = false
            return true
        }
        if (currentPage == 2 && isAssetSearchOpen) {
            isAssetSearchOpen = false
            return true
        }
        if (currentPage != 0) {
            currentPage = 0
            return true
        }
        onMinimizeRequest?.invoke()
        return true
    }
}

object MiuixAutoTrackConfirmEntry {
    @JvmStatic
    fun attach(
        activity: AppCompatActivity,
        fromPeek: Boolean,
        controller: MiuixAutoTrackController,
        onMinimized: Runnable,
        onDismissed: Runnable
    ) {
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    MiuixAutoTrackConfirmScreen(
                        activity = activity,
                        fromPeek = fromPeek,
                        controller = controller,
                        onMinimized = { onMinimized.run() },
                        onDismissed = { onDismissed.run() }
                    )
                }
            }
        }
        activity.setContentView(composeView)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixAutoTrackConfirmScreen(
    activity: AppCompatActivity,
    fromPeek: Boolean,
    controller: MiuixAutoTrackController,
    onMinimized: () -> Unit,
    onDismissed: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()
    val state = remember { AutoTrackConfirmState.getInstance() }
    val config = remember { AssistantConfig(context) }

    var currentType by remember { mutableIntStateOf(state.type) }
    var amountText by remember { mutableStateOf(state.amountText.orEmpty()) }
    var selectedCategory by remember { mutableStateOf(state.category.orEmpty()) }
    var selectedSubCategory by remember { mutableStateOf(state.subCategory) }
    var customCategory by remember { mutableStateOf(state.customCategory.orEmpty()) }
    var targetObject by remember { mutableStateOf(state.targetObject.orEmpty()) }
    var noteText by remember { mutableStateOf(state.note.orEmpty()) }
    var remarkText by remember { mutableStateOf(state.remark.orEmpty()) }
    var selectedAssetId by remember {
        mutableIntStateOf(
            if (state.selectedAssetId >= 0) state.selectedAssetId
            else if (state.matchedAssetId > 0) state.matchedAssetId
            else config.defaultAssetId
        )
    }
    var currencySymbol by remember { mutableStateOf(state.currencySymbol.ifBlank { "¥" }) }
    var photoPath by remember { mutableStateOf(state.photoPath) }
    var transactionTime by remember { mutableLongStateOf(state.transactionTime) }
    var excludeFromBudget by remember { mutableStateOf(state.excludeFromBudget) }
    var isReimbursable by remember { mutableStateOf(state.isReimbursable) }
    val isCurrencyEnabled = remember {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("enable_currency", false)
    }

    val loadedAssets = remember { mutableStateListOf<AssetAccount>() }
    LaunchedEffect(Unit) {
        if (config.isAssetsEnabled) {
            val list = withContext(Dispatchers.IO) {
                val db = AppDatabase.getDatabase(context.applicationContext)
                val assets = db.assetAccountDao().allAssetsSync.orEmpty()
                val liabilities = db.assetAccountDao().getAssetsByTypeSync(1).orEmpty()
                buildList {
                    add(AssetAccount("不关联资产", 0.0, 0).apply { id = 0 })
                    addAll(assets)
                    addAll(liabilities)
                }
            }
            loadedAssets.clear()
            loadedAssets.addAll(list)
        }
    }

    var expenseCategories by remember { mutableStateOf(loadFilteredCategories(context, 0)) }
    var incomeCategories by remember { mutableStateOf(loadFilteredCategories(context, 1)) }
    val activeParents = if (currentType == 1) incomeCategories else expenseCategories
    LaunchedEffect(currentType, activeParents) {
        if (selectedCategory.isEmpty() || (!activeParents.contains(selectedCategory) && selectedCategory != "自定义")) {
            selectedCategory = activeParents.firstOrNull() ?: "其他"
            selectedSubCategory = null
        }
    }

    fun saveDraftToState() {
        state.amountText = amountText
        state.type = currentType
        state.category = selectedCategory
        state.subCategory = selectedSubCategory
        state.customCategory = customCategory
        state.note = noteText
        state.remark = remarkText
        state.targetObject = targetObject
        state.selectedAssetId = selectedAssetId
        state.currencySymbol = currencySymbol
        state.photoPath = photoPath
        state.transactionTime = transactionTime
        state.excludeFromBudget = excludeFromBudget
        state.isReimbursable = isReimbursable
    }

    var cardHeightPx by remember { mutableFloatStateOf(with(density) { 520.dp.toPx() }) }
    val peekPx = remember { MinimizedAutoTrackHandle.getPeekContentHeightPx(context).toFloat() }
    val cardOffsetY = remember { Animatable(if (fromPeek) (cardHeightPx - peekPx).coerceAtLeast(0f) else cardHeightPx) }
    val scrimAlpha = remember { Animatable(0f) }
    var isMinimizing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch {
            cardOffsetY.animateTo(
                0f,
                animationSpec = tween(if (fromPeek) 340 else 320, easing = HyperOsEase)
            )
        }
        launch {
            scrimAlpha.animateTo(
                0.45f,
                animationSpec = tween(if (fromPeek) 340 else 320, easing = HyperOsEase)
            )
        }
    }

    fun triggerMinimize() {
        if (isMinimizing) return
        isMinimizing = true
        saveDraftToState()
        scope.launch {
            val targetY = (cardHeightPx - peekPx).coerceAtLeast(0f)
            launch { cardOffsetY.animateTo(targetY, tween(280, easing = HyperOsEase)) }
            launch { scrimAlpha.animateTo(0f, tween(280, easing = HyperOsEase)) }
        }.invokeOnCompletion {
            onMinimized()
        }
    }

    controller.onMinimizeRequest = { triggerMinimize() }

    val dragThresholdPx = with(density) { 64.dp.toPx() }
    val minorDragPx = with(density) { 16.dp.toPx() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim: strict sibling of Card; drag/collapse/expand ONLY adjusts scrimAlpha
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha.value.coerceIn(0f, 0.45f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { triggerMinimize() }
        )

        // BottomSheet Card: strict sibling of Scrim; alpha NEVER fades during drag
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .onSizeChanged { cardHeightPx = it.height.toFloat() }
                .graphicsLayer { translationY = cardOffsetY.value }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Drag Handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                val next = (cardOffsetY.value + delta).coerceAtLeast(0f)
                                val maxSpan = (cardHeightPx - peekPx).coerceAtLeast(1f)
                                scope.launch {
                                    cardOffsetY.snapTo(next)
                                    scrimAlpha.snapTo(0.45f * (1f - (next / maxSpan).coerceIn(0f, 1f)))
                                }
                            },
                            onDragStopped = { velocity ->
                                if (cardOffsetY.value > dragThresholdPx ||
                                    (velocity > 900f && cardOffsetY.value > minorDragPx)
                                ) {
                                    triggerMinimize()
                                } else {
                                    scope.launch {
                                        launch { cardOffsetY.animateTo(0f, tween(260, easing = HyperOsEase)) }
                                        launch { scrimAlpha.animateTo(0.45f, tween(260, easing = HyperOsEase)) }
                                    }
                                }
                            }
                        )
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.outline.copy(alpha = 0.45f))
                    )
                }

                AnimatedContent(
                    targetState = controller.currentPage,
                    transitionSpec = {
                        val forward = targetState > initialState
                        slideInHorizontally(
                            animationSpec = tween(260, easing = HyperOsEase),
                            initialOffsetX = { w -> if (forward) w else -w }
                        ) togetherWith slideOutHorizontally(
                            animationSpec = tween(260, easing = HyperOsEase),
                            targetOffsetX = { w -> if (forward) -w else w }
                        )
                    },
                    label = "autotrack_inner_pages"
                ) { page ->
                    when (page) {
                        1 -> AutoTrackCategoryPickerPage(
                            currentType = currentType,
                            parents = activeParents,
                            selectedCategory = selectedCategory,
                            selectedSubCategory = selectedSubCategory,
                            isSearchOpen = controller.isCatSearchOpen,
                            onToggleSearch = { controller.isCatSearchOpen = !controller.isCatSearchOpen },
                            onBack = { controller.currentPage = 0 },
                            onSelect = { parent, sub ->
                                selectedCategory = parent
                                selectedSubCategory = sub
                                controller.currentPage = 0
                            },
                            onCategoriesChanged = {
                                expenseCategories = loadFilteredCategories(context, 0)
                                incomeCategories = loadFilteredCategories(context, 1)
                            }
                        )
                        2 -> AutoTrackAssetPickerPage(
                            assets = loadedAssets,
                            selectedAssetId = selectedAssetId,
                            isSearchOpen = controller.isAssetSearchOpen,
                            onToggleSearch = { controller.isAssetSearchOpen = !controller.isAssetSearchOpen },
                            onBack = { controller.currentPage = 0 },
                            onSelect = { id ->
                                selectedAssetId = id
                                controller.currentPage = 0
                            }
                        )
                        else -> AutoTrackMainPage(
                            activity = activity,
                            currentType = currentType,
                            onTypeChange = { t ->
                                currentType = t
                                selectedSubCategory = null
                            },
                            isCurrencyEnabled = isCurrencyEnabled,
                            currencySymbol = currencySymbol,
                            onCurrencyClick = {
                                val next = CurrencyUtils.getNextCurrency(currencySymbol)
                                currencySymbol = next
                            },
                            amountText = amountText,
                            onAmountChange = { amountText = it },
                            activeParents = activeParents,
                            selectedCategory = selectedCategory,
                            selectedSubCategory = selectedSubCategory,
                            onSelectCategory = { cat ->
                                selectedCategory = cat
                                selectedSubCategory = null
                            },
                            onSelectSubCategory = { sub -> selectedSubCategory = sub },
                            onOpenCategoryPicker = { controller.currentPage = 1 },
                            customCategory = customCategory,
                            onCustomCategoryChange = { customCategory = it },
                            targetObject = targetObject,
                            onTargetObjectChange = { targetObject = it },
                            showAssetRow = config.isAssetsEnabled,
                            assetName = loadedAssets.firstOrNull { it.id == selectedAssetId }?.name ?: "不关联资产",
                            onOpenAssetPicker = { controller.currentPage = 2 },
                            noteText = noteText,
                            onNoteChange = { noteText = it },
                            remarkText = remarkText,
                            onRemarkChange = { remarkText = it },
                            transactionTime = transactionTime,
                            onPickTime = {
                                val cal = Calendar.getInstance().apply {
                                    if (transactionTime > 0L) timeInMillis = transactionTime
                                }
                                MiuixDatePickerHelper.showDatePicker(
                                    activity,
                                    cal.get(Calendar.YEAR),
                                    cal.get(Calendar.MONTH) + 1,
                                    cal.get(Calendar.DAY_OF_MONTH)
                                ) { y, m, d ->
                                    MiuixDatePickerHelper.showTimePicker(
                                        activity,
                                        cal.get(Calendar.HOUR_OF_DAY),
                                        cal.get(Calendar.MINUTE)
                                    ) { h, min ->
                                        val picked = Calendar.getInstance().apply {
                                            set(y, m - 1, d, h, min, 0)
                                        }
                                        transactionTime = picked.timeInMillis
                                    }
                                }
                            },
                            excludeFromBudget = excludeFromBudget,
                            onToggleExcludeBudget = { excludeFromBudget = !excludeFromBudget },
                            isReimbursable = isReimbursable,
                            onToggleReimburse = { isReimbursable = !isReimbursable },
                            photoPath = photoPath,
                            onPickPhoto = {
                                val intent = Intent(activity, PhotoActionActivity::class.java).apply {
                                    putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, PhotoActionActivity.ACTION_SELECT)
                                    putExtra(PhotoActionActivity.EXTRA_RECEIVER, object : ResultReceiver(Handler(Looper.getMainLooper())) {
                                        override fun onReceiveResult(resultCode: Int, resultData: android.os.Bundle?) {
                                            if (resultCode == 1 && resultData != null) {
                                                photoPath = resultData.getString(PhotoActionActivity.KEY_RESULT_URI)
                                            }
                                        }
                                    })
                                }
                                activity.startActivity(intent)
                            },
                            onViewPhoto = {
                                val p = photoPath ?: return@AutoTrackMainPage
                                val intent = Intent(activity, PhotoActionActivity::class.java).apply {
                                    putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, PhotoActionActivity.ACTION_VIEW)
                                    putExtra(PhotoActionActivity.EXTRA_IMAGE_URI, p)
                                }
                                activity.startActivity(intent)
                            },
                            onCancel = {
                                SelectToSpeakService.clearLastContentSignature()
                                SelectToSpeakService.dismissAutoTrackSession()
                                onDismissed()
                            },
                            onSave = {
                                val finalAmount = amountText.trim().toDoubleOrNull()
                                if (finalAmount == null || finalAmount <= 0.0) {
                                    Toast.makeText(context, "金额错误", Toast.LENGTH_SHORT).show()
                                    return@AutoTrackMainPage
                                }
                                var finalCat = selectedCategory
                                var targetObj: String? = null
                                var liabilityLoanType = -1
                                if (currentType == 3) {
                                    targetObj = targetObject.trim()
                                    if (targetObj.isEmpty()) {
                                        Toast.makeText(context, "请输入负债对象", Toast.LENGTH_SHORT).show()
                                        return@AutoTrackMainPage
                                    }
                                    liabilityLoanType = 1
                                } else if (currentType == 4) {
                                    targetObj = targetObject.trim()
                                    if (targetObj.isEmpty()) {
                                        Toast.makeText(context, "请输入借出对象", Toast.LENGTH_SHORT).show()
                                        return@AutoTrackMainPage
                                    }
                                    liabilityLoanType = 2
                                } else if (finalCat == "自定义") {
                                    val c = customCategory.trim()
                                    finalCat = if (c.isNotEmpty()) c else if (currentType == 1) "退款" else "其他"
                                }
                                var finalRemark = remarkText.trim()
                                if (isReimbursable && !finalRemark.contains("报销")) {
                                    finalRemark = if (finalRemark.isEmpty()) "[可报销]" else "$finalRemark [可报销]"
                                }
                                val assetIdInt = if (config.isAssetsEnabled) selectedAssetId else 0
                                val finalSymbol = if (isCurrencyEnabled) currencySymbol else "¥"

                                HapticUtils.confirm(hostView)
                                SelectToSpeakService.saveTransactionToDatabase(
                                    context.applicationContext,
                                    finalAmount,
                                    currentType,
                                    finalCat,
                                    selectedSubCategory,
                                    noteText,
                                    finalRemark,
                                    assetIdInt,
                                    finalSymbol,
                                    photoPath,
                                    transactionTime,
                                    targetObj,
                                    liabilityLoanType,
                                    excludeFromBudget
                                )
                                SelectToSpeakService.dismissAutoTrackSession()
                                Toast.makeText(context, "已记账", Toast.LENGTH_SHORT).show()
                                onDismissed()
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoTrackMainPage(
    activity: AppCompatActivity,
    currentType: Int,
    onTypeChange: (Int) -> Unit,
    isCurrencyEnabled: Boolean,
    currencySymbol: String,
    onCurrencyClick: () -> Unit,
    amountText: String,
    onAmountChange: (String) -> Unit,
    activeParents: List<String>,
    selectedCategory: String,
    selectedSubCategory: String?,
    onSelectCategory: (String) -> Unit,
    onSelectSubCategory: (String?) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    customCategory: String,
    onCustomCategoryChange: (String) -> Unit,
    targetObject: String,
    onTargetObjectChange: (String) -> Unit,
    showAssetRow: Boolean,
    assetName: String,
    onOpenAssetPicker: () -> Unit,
    noteText: String,
    onNoteChange: (String) -> Unit,
    remarkText: String,
    onRemarkChange: (String) -> Unit,
    transactionTime: Long,
    onPickTime: () -> Unit,
    excludeFromBudget: Boolean,
    onToggleExcludeBudget: () -> Unit,
    isReimbursable: Boolean,
    onToggleReimburse: () -> Unit,
    photoPath: String?,
    onPickPhoto: () -> Unit,
    onViewPhoto: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit
) {
    val context = LocalContext.current
    val subs = remember(selectedCategory) {
        CategoryManager.getSubCategories(context, selectedCategory).orEmpty()
    }
    val timeLabel = remember(transactionTime) {
        val ts = if (transactionTime > 0L) transactionTime else System.currentTimeMillis()
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Type tabs
        val types = listOf(0 to "支出", 1 to "收入", 3 to "负债", 4 to "借出")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            types.forEach { (t, label) ->
                val selected = currentType == t
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MiuixTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onTypeChange(t) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }

        // Amount row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isCurrencyEnabled) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        .clickable(onClick = onCurrencyClick)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(currencySymbol, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.primary)
                }
            } else {
                Text("¥", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
            }

            BasicTextField(
                value = amountText,
                onValueChange = onAmountChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = TextStyle(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.primaryContainer)
                    .clickable(onClick = onOpenCategoryPicker)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val catSummary = if (!selectedSubCategory.isNullOrBlank()) "$selectedCategory/$selectedSubCategory" else selectedCategory
                Text(catSummary, fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onPrimaryContainer)
            }
        }

        // Category pills or target input
        if (currentType == 3 || currentType == 4) {
            MiuixOs4TextField(
                value = targetObject,
                onValueChange = onTargetObjectChange,
                label = if (currentType == 3) "负债对象（必填）" else "借出对象（必填）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(activeParents + "自定义") { cat ->
                    val selected = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onSelectCategory(cat) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = cat,
                            fontSize = 13.sp,
                            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (selectedCategory == "自定义") {
                MiuixOs4TextField(
                    value = customCategory,
                    onValueChange = onCustomCategoryChange,
                    label = "输入自定义分类",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (subs.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    subs.forEach { sub ->
                        val selected = selectedSubCategory == sub
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) MiuixTheme.colorScheme.primaryContainer else MiuixTheme.colorScheme.surfaceContainerHigh)
                                .clickable { onSelectSubCategory(if (selected) null else sub) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = sub,
                                fontSize = 12.sp,
                                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }
        }

        if (showAssetRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .clickable(onClick = onOpenAssetPicker)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("资产账户", fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(assetName, fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurface)
                    MiuixSymbolIcon(
                        symbol = MiuixIcons.Symbol.ChevronForward,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiuixOs4TextField(
                value = noteText,
                onValueChange = onNoteChange,
                label = "账单摘要",
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            MiuixOs4TextField(
                value = remarkText,
                onValueChange = onRemarkChange,
                label = "备注",
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        // Action chips
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AssistChip(text = timeLabel, selected = transactionTime > 0L, onClick = onPickTime)
            AssistChip(text = "不计入预算", selected = excludeFromBudget, onClick = onToggleExcludeBudget)
            AssistChip(text = "可报销", selected = isReimbursable, onClick = onToggleReimburse)
            AssistChip(text = if (photoPath != null) "重拍/换图" else "拍照/图", selected = photoPath != null, onClick = onPickPhoto)
            if (photoPath != null) {
                AssistChip(text = "看图", selected = false, onClick = onViewPhoto)
            }
        }

        // Bottom buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = onCancel,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "保存",
                onClick = onSave,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary()
            )
        }
    }
}

@Composable
private fun AssistChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MiuixTheme.colorScheme.primaryContainer else MiuixTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
private fun AutoTrackCategoryPickerPage(
    currentType: Int,
    parents: List<String>,
    selectedCategory: String,
    selectedSubCategory: String?,
    isSearchOpen: Boolean,
    onToggleSearch: () -> Unit,
    onBack: () -> Unit,
    onSelect: (String, String?) -> Unit,
    onCategoriesChanged: () -> Unit
) {
    val context = LocalContext.current
    var focusedParent by remember(parents, selectedCategory) {
        mutableStateOf(if (parents.contains(selectedCategory)) selectedCategory else parents.firstOrNull().orEmpty())
    }
    var searchQuery by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 380.dp, max = 500.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Back,
                    contentDescription = "返回",
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(onClick = onBack)
                )
                Text("选择分类", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
            }
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Search,
                contentDescription = "搜索",
                modifier = Modifier
                    .size(22.dp)
                    .clickable(onClick = onToggleSearch)
            )
        }

        if (isSearchOpen) {
            MiuixOs4TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "搜索分类...",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        val filteredParents = remember(parents, searchQuery) {
            val q = searchQuery.trim()
            if (q.isEmpty()) parents else parents.filter { it.contains(q, ignoreCase = true) }
        }
        val subs = remember(focusedParent, searchQuery) {
            val raw = CategoryManager.getSubCategories(context, focusedParent).orEmpty()
            val q = searchQuery.trim()
            if (q.isEmpty()) raw else raw.filter { it.contains(q, ignoreCase = true) }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(0.42f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredParents) { p ->
                    val focused = p == focusedParent
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (focused) MiuixTheme.colorScheme.primaryContainer else MiuixTheme.colorScheme.surfaceContainerHigh)
                            .clickable { focusedParent = p }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = p,
                            fontSize = 13.5.sp,
                            color = if (focused) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                MiuixDialogHelper.showTextInputDialog(context as android.app.Activity, "添加分类", "输入分类名称", "确定", "取消") { name ->
                                    val trimmed = name.trim()
                                    if (trimmed.isEmpty() || trimmed == "自定义" || SampleFilter.isExcludedChannelCategory(trimmed)) {
                                        Toast.makeText(context, "不支持该分类名称", Toast.LENGTH_SHORT).show()
                                    } else {
                                        val list = (if (currentType == 1) CategoryManager.getIncomeCategories(context) else CategoryManager.getExpenseCategories(context)).orEmpty().toMutableList()
                                        if (!list.contains(trimmed)) list.add(trimmed)
                                        if (currentType == 1) CategoryManager.saveIncomeCategories(context, list) else CategoryManager.saveExpenseCategories(context, list)
                                        onCategoriesChanged()
                                        focusedParent = trimmed
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text("+ 添加分类", fontSize = 13.sp, color = MiuixTheme.colorScheme.primary)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(0.58f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onSelect(focusedParent, null) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text("${focusedParent}其它", fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurface)
                    }
                }
                items(subs) { sub ->
                    val selected = focusedParent == selectedCategory && sub == selectedSubCategory
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onSelect(focusedParent, sub) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = sub,
                            fontSize = 13.5.sp,
                            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                MiuixDialogHelper.showTextInputDialog(context as android.app.Activity, "添加二级分类", "输入子分类名称", "确定", "取消") { name ->
                                    val trimmed = name.trim()
                                    if (trimmed.isEmpty() || trimmed == "自定义" || SampleFilter.isExcludedChannelCategory(trimmed)) {
                                        Toast.makeText(context, "不支持该分类名称", Toast.LENGTH_SHORT).show()
                                    } else {
                                        val list = CategoryManager.getSubCategories(context, focusedParent).orEmpty().toMutableList()
                                        if (!list.contains(trimmed)) list.add(trimmed)
                                        CategoryManager.saveSubCategories(context, focusedParent, list)
                                        onSelect(focusedParent, trimmed)
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text("+ 添加子类", fontSize = 13.sp, color = MiuixTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoTrackAssetPickerPage(
    assets: List<AssetAccount>,
    selectedAssetId: Int,
    isSearchOpen: Boolean,
    onToggleSearch: () -> Unit,
    onBack: () -> Unit,
    onSelect: (Int) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(assets, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) assets else assets.filter { it.name.orEmpty().contains(q, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 340.dp, max = 480.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Back,
                    contentDescription = "返回",
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(onClick = onBack)
                )
                Text("选择账户", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
            }
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Search,
                contentDescription = "搜索",
                modifier = Modifier
                    .size(22.dp)
                    .clickable(onClick = onToggleSearch)
            )
        }

        if (isSearchOpen) {
            MiuixOs4TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "搜索账户...",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { acc ->
                val selected = acc.id == selectedAssetId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) MiuixTheme.colorScheme.primaryContainer else MiuixTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onSelect(acc.id) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(acc.name.orEmpty(), fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                    if (acc.id != 0) {
                        Text(
                            String.format(Locale.CHINA, "¥%.2f", acc.amount),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        }
    }
}

private fun loadFilteredCategories(context: Context, type: Int): List<String> {
    val raw = if (type == 1) CategoryManager.getIncomeCategories(context) else CategoryManager.getExpenseCategories(context)
    return raw.orEmpty()
        .mapNotNull { it?.trim() }
        .filter { it.isNotEmpty() && it != "自定义" && !SampleFilter.isExcludedChannelCategory(it) }
        .distinct()
        .ifEmpty { listOf("其他") }
}
