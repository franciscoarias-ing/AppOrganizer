package com.francisco.nexoappslabs

import android.content.Context
import android.graphics.Rect
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView

class HomeCategorySectionController(
    private val context: Context,
    private val allAppsProvider: () -> List<InstalledApp>,
    private val onAppClick: (InstalledApp) -> Unit,
    private val onAppLongPress: (InstalledApp) -> Unit,
    private val trashOverlayProvider: (() -> TextView?)? = null
) {
    private var root: LinearLayout? = null
    private var recyclerView: RecyclerView? = null
    private var adapter: CategoryGridAdapter? = null
    private var trashZone: TextView? = null
    private var expandedCategoryId: String? = null
    private var categoryTouchHelper: ItemTouchHelper? = null
    private var draggingCategoryId: String? = null
    private var categoryDragActive: Boolean = false
    private var categoryOrderDirty: Boolean = false
    private var dragCleanupRunnable: Runnable? = null
    private var lastDragDrawAtMs: Long = 0L
    private var lastTouchOverTrash: Boolean = false
    private var deleteConfirmationPending: Boolean = false
    private var dragPreviewDrawable: BitmapDrawable? = null
    private var dragPreviewRoot: View? = null
    private var dragSequence: Int = 0

    private val columns: Int
        get() = UiConstants.HOME_CATEGORY_COLUMNS

    fun addTo(parent: LinearLayout) {
        val section = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, AppUiUtils.dp(context, 4), 0, AppUiUtils.dp(context, 12))
        }
        root = section
        parent.addView(section)
        render()
    }

    fun refresh() {
        if (categoryDragActive || draggingCategoryId != null) {
            scheduleDragCleanup(persistOrder = true)
            recyclerView?.postDelayed({
                if (!categoryDragActive && draggingCategoryId == null) {
                    render()
                }
            }, 180L)
            return
        }
        render()
    }

    fun openCategory(categoryName: String) {
        val category = currentCategories().firstOrNull {
            it.displayName.equals(categoryName, ignoreCase = true) ||
                it.originalName.equals(categoryName, ignoreCase = true)
        } ?: return
        toggleExpandedCategory(category)
    }

    fun collapseCurrent() {
        cleanupCategoryDrag(persistOrder = true)
        expandedCategoryId = null
        adapter?.setExpandedId(null)
    }

    private fun render() {
        val host = root ?: return
        cleanupCategoryDrag(persistOrder = false)
        setTrashActive(active = false)
        trashZone = null
        host.removeAllViews()
        host.addView(header())

        val categories = currentCategories()
        if (categories.isEmpty()) {
            host.addView(AppUiUtils.miniEmpty(context, "Sin categorías disponibles."))
            return
        }

        val gridLayoutManager = GridLayoutManager(context, columns)
        val rv = RecyclerView(context).apply {
            layoutManager = gridLayoutManager
            overScrollMode = RecyclerView.OVER_SCROLL_NEVER
            isNestedScrollingEnabled = false
            itemAnimator = null
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val gridAdapter = CategoryGridAdapter(
            items = categories,
            expandedId = expandedCategoryId,
            onCategoryClick = { category -> toggleExpandedCategory(category) },
            onStartDrag = { holder, category -> startCategoryDrag(holder, category) }
        ) { ordered ->
            CategoryProManager.saveOrder(context, ordered.map { it.id })
        }

        adapter = gridAdapter
        rv.adapter = gridAdapter
        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return if (gridAdapter.isPanelPosition(position)) columns else 1
            }
        }

        recyclerView = rv
        attachCategoryDragHelper(rv, gridAdapter)
        rv.setOnTouchListener { _, event ->
            handleCategoryTouch(event)
            false
        }
        host.addView(rv)
        ensureTrashTarget()
        rv.post { updateRecyclerHeight() }
    }

    private fun header(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, AppUiUtils.dp(context, 2), 0, AppUiUtils.dp(context, 12))

            addView(TextView(context).apply {
                text = "Categorías"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiConstants.TEXT_PRIMARY)
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            addView(headerAction("Crear") {
                CategoryCreateBottomSheet.show(context, allAppsProvider()) {
                    expandedCategoryId = null
                    render()
                }
            })

            addView(headerAction("Restablecer") {
                confirmReset()
            })
        }
    }

    private fun headerAction(textValue: String, action: () -> Unit): TextView {
        return TextView(context).apply {
            text = textValue
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(UiConstants.ACCENT)
            includeFontPadding = false
            background = LauncherUiFactory.pillBackground(context)
            setPadding(AppUiUtils.dp(context, 12), 0, AppUiUtils.dp(context, 12), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                AppUiUtils.dp(context, UiConstants.HEADER_BUTTON_HEIGHT_DP)
            ).apply { marginStart = AppUiUtils.dp(context, 8) }
            isClickable = true
            isFocusable = true
            setOnClickListener { AnimationUtils.press(this) { action() } }
        }
    }

    private fun startCategoryDrag(
        holder: CategoryGridAdapter.CategoryHolder,
        category: CategoryProManager.CategoryUiModel
    ) {
        if (categoryDragActive || draggingCategoryId != null) return

        // Reordenar con un panel expandido inserta filas mixtas (category + panel).
        // Cerramos primero el panel y reiniciamos el drag en el siguiente ciclo de UI
        // para no usar un ViewHolder invalidado por notifyDataSetChanged().
        if (expandedCategoryId != null) {
            expandedCategoryId = null
            adapter?.setExpandedId(null)
            recyclerView?.post {
                findVisibleCategoryHolder(category.id)?.let { visibleHolder ->
                    beginCategoryDrag(visibleHolder, category)
                }
            }
            return
        }

        beginCategoryDrag(holder, category)
    }

    private fun beginCategoryDrag(
        holder: CategoryGridAdapter.CategoryHolder,
        category: CategoryProManager.CategoryUiModel
    ) {
        if (holder.bindingAdapterPosition == RecyclerView.NO_POSITION) return
        cancelScheduledDragCleanup()
        draggingCategoryId = category.id
        categoryOrderDirty = false
        lastTouchOverTrash = false
        deleteConfirmationPending = false
        dragSequence += 1
        setTrashActive(active = true)
        categoryTouchHelper?.startDrag(holder)
        recyclerView?.postDelayed({
            if (draggingCategoryId == category.id && !categoryDragActive) {
                cleanupCategoryDrag(persistOrder = false)
            }
        }, 180L)
    }

    private fun findVisibleCategoryHolder(categoryId: String): CategoryGridAdapter.CategoryHolder? {
        val rv = recyclerView ?: return null
        for (i in 0 until rv.childCount) {
            val holder = rv.getChildViewHolder(rv.getChildAt(i)) as? CategoryGridAdapter.CategoryHolder
            if (holder?.boundCategoryId == categoryId) return holder
        }
        return null
    }

    private fun attachCategoryDragHelper(
        rv: RecyclerView,
        gridAdapter: CategoryGridAdapter
    ) {
        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false
            override fun isItemViewSwipeEnabled(): Boolean = false

            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                if (viewHolder !is CategoryGridAdapter.CategoryHolder) return 0
                if (gridAdapter.hasExpandedPanel()) return 0
                val dragFlags = ItemTouchHelper.UP or ItemTouchHelper.DOWN or
                    ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
                return makeMovementFlags(dragFlags, 0)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                source: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                if (source !is CategoryGridAdapter.CategoryHolder || target !is CategoryGridAdapter.CategoryHolder) {
                    return false
                }
                return gridAdapter.moveCategoryByAdapterPosition(
                    source.bindingAdapterPosition,
                    target.bindingAdapterPosition
                )
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                when (actionState) {
                    ItemTouchHelper.ACTION_STATE_DRAG -> {
                        if (viewHolder is CategoryGridAdapter.CategoryHolder) {
                            categoryDragActive = true
                            draggingCategoryId = viewHolder.boundCategoryId ?: draggingCategoryId
                            viewHolder.itemView.alpha = 0.72f
                            viewHolder.itemView.scaleX = 1.04f
                            viewHolder.itemView.scaleY = 1.04f
                            viewHolder.itemView.elevation = AppUiUtils.dp(context, 14).toFloat()
                            viewHolder.itemView.bringToFront()
                            setTrashActive(active = true)
                            requestParentDragInterception(disallow = true)
                        }
                    }
                    ItemTouchHelper.ACTION_STATE_IDLE -> {
                        // Failsafe fuerte para reordenamiento: algunos dispositivos no disparan
                        // clearView de forma confiable cuando el RecyclerView vive dentro del ScrollView.
                        // Usamos el token del drag para no cerrar un nuevo drag iniciado inmediatamente después.
                        val token = dragSequence
                        recyclerView?.postDelayed({ finishIdleDragIfStillCurrent(token) }, 80L)
                        recyclerView?.postDelayed({ finishIdleDragIfStillCurrent(token) }, 220L)
                    }
                }
            }

            override fun onChildDraw(
                c: android.graphics.Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder is CategoryGridAdapter.CategoryHolder) {
                    lastDragDrawAtMs = System.currentTimeMillis()
                    val overTrash = lastTouchOverTrash || isViewOnTrash(viewHolder.itemView)
                    if (overTrash) {
                        createOrUpdateDragPreview(viewHolder.itemView)
                    } else {
                        removeDragPreview()
                    }
                    setTrashActive(active = true, hot = overTrash)
                    maybeAutoScroll(viewHolder.itemView)
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                // IMPORTANTE: calcular el drop ANTES de super.clearView().
                // super.clearView() restaura translationX/Y; si evaluamos después,
                // el item ya volvió a su celda y la intersección con el basurero falla.
                val droppedOnTrash = viewHolder is CategoryGridAdapter.CategoryHolder &&
                    (lastTouchOverTrash || isViewOnTrash(viewHolder.itemView))
                val draggedId = (viewHolder as? CategoryGridAdapter.CategoryHolder)?.boundCategoryId
                    ?: draggingCategoryId
                val category = draggedId?.let { gridAdapter.categoryById(it) }

                super.clearView(recyclerView, viewHolder)

                resetDraggedView(viewHolder.itemView)

                if (droppedOnTrash && category != null) {
                    deleteConfirmationPending = true
                    cleanupCategoryDrag(persistOrder = false)
                    // Deferimos el diálogo para no competir con la animación interna
                    // de ItemTouchHelper. Esto evita que la tarjeta quede flotando/pegada.
                    viewHolder.itemView.post { confirmDelete(category) }
                } else {
                    cleanupCategoryDrag(persistOrder = true)
                }
            }
        })

        categoryTouchHelper = helper
        helper.attachToRecyclerView(rv)

    }

    private fun handleCategoryTouch(event: MotionEvent) {
        if (categoryDragActive || draggingCategoryId != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_MOVE -> {
                    lastTouchOverTrash = isPointOnTrash(event.rawX.toInt(), event.rawY.toInt())
                    setTrashActive(active = true, hot = lastTouchOverTrash)
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    lastTouchOverTrash = isPointOnTrash(event.rawX.toInt(), event.rawY.toInt())
                    val shouldDelete = lastTouchOverTrash && !deleteConfirmationPending
                    recyclerView?.postDelayed({
                        finishDragFromTouchEnd(shouldDelete)
                    }, 90L)
                }
            }
        }
    }

    private fun finishDragFromTouchEnd(shouldDelete: Boolean) {
        if (!categoryDragActive && draggingCategoryId == null) return
        val category = draggingCategoryId?.let { adapter?.categoryById(it) }
        cleanupCategoryDrag(persistOrder = !shouldDelete)
        if (shouldDelete && category != null) {
            deleteConfirmationPending = true
            recyclerView?.post { confirmDelete(category) }
        }
    }

    private fun requestParentDragInterception(disallow: Boolean) {
        var parent = recyclerView?.parent
        while (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow)
            parent = parent.parent
        }
    }

    private fun cancelScheduledDragCleanup() {
        dragCleanupRunnable?.let { runnable ->
            recyclerView?.removeCallbacks(runnable)
            root?.removeCallbacks(runnable)
        }
        dragCleanupRunnable = null
    }

    private fun scheduleDragCleanup(persistOrder: Boolean) {
        val rv = recyclerView
        cancelScheduledDragCleanup()
        val runnable = Runnable {
            val dragWasDrawingRecently = System.currentTimeMillis() - lastDragDrawAtMs < 180L
            if (categoryDragActive && dragWasDrawingRecently) {
                scheduleDragCleanup(persistOrder = persistOrder)
            } else if (categoryDragActive || draggingCategoryId != null) {
                cleanupCategoryDrag(persistOrder = persistOrder)
            }
        }
        dragCleanupRunnable = runnable
        rv?.postDelayed(runnable, 120L) ?: root?.postDelayed(runnable, 120L)
    }

    private fun finishIdleDragIfStillCurrent(token: Int) {
        if (token != dragSequence) return
        if (deleteConfirmationPending || lastTouchOverTrash) return
        if (categoryDragActive || draggingCategoryId != null || trashZone?.visibility == View.VISIBLE) {
            cleanupCategoryDrag(persistOrder = true)
        }
    }

    private fun forceHideTrashOverlay() {
        val trash = trashZone ?: return
        trash.animate().cancel()
        trash.clearAnimation()
        trash.alpha = 0f
        trash.visibility = View.GONE
        trash.isPressed = false
        trash.isSelected = false
        trash.requestLayout()
        // Segundo pase: protege contra callbacks tardíos de ItemTouchHelper/onChildDraw.
        trash.postDelayed({
            if (!categoryDragActive && draggingCategoryId == null && !deleteConfirmationPending) {
                trash.animate().cancel()
                trash.alpha = 0f
                trash.visibility = View.GONE
            }
        }, 120L)
    }

    private fun createOrUpdateDragPreview(view: View) {
        val rootView = view.rootView ?: return
        val drawable = dragPreviewDrawable ?: run {
            if (view.width <= 0 || view.height <= 0) return
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            view.draw(canvas)
            BitmapDrawable(context.resources, bitmap).also { created ->
                created.alpha = 245
                rootView.overlay.add(created)
                dragPreviewDrawable = created
                dragPreviewRoot = rootView
            }
        }

        val rootLocation = IntArray(2)
        val viewLocation = IntArray(2)
        rootView.getLocationOnScreen(rootLocation)
        view.getLocationOnScreen(viewLocation)
        val left = viewLocation[0] - rootLocation[0]
        val top = viewLocation[1] - rootLocation[1]
        drawable.setBounds(left, top, left + view.width, top + view.height)
        rootView.invalidate()
    }

    private fun removeDragPreview() {
        val drawable = dragPreviewDrawable ?: return
        dragPreviewRoot?.overlay?.remove(drawable)
        dragPreviewDrawable = null
        dragPreviewRoot = null
    }

    private fun cleanupCategoryDrag(persistOrder: Boolean) {
        cancelScheduledDragCleanup()
        val shouldPersist = persistOrder && categoryOrderDirty
        categoryDragActive = false
        draggingCategoryId = null
        categoryOrderDirty = false
        lastDragDrawAtMs = 0L
        lastTouchOverTrash = false
        requestParentDragInterception(disallow = false)
        recyclerView?.let { rv ->
            for (i in 0 until rv.childCount) {
                resetDraggedView(rv.getChildAt(i))
            }
        }
        removeDragPreview()
        setTrashActive(active = false)
        forceHideTrashOverlay()
        if (shouldPersist) {
            adapter?.persistOrder()
        }
    }

    private fun resetDraggedView(view: View) {
        view.animate().cancel()
        view.translationX = 0f
        view.translationY = 0f
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
        view.elevation = 0f
    }

    private fun isViewOnTrash(view: View): Boolean {
        val trash = trashZone ?: return false
        val rv = recyclerView ?: return false
        if (trash.visibility != View.VISIBLE || trash.alpha <= 0f) return false

        val trashRect = Rect()
        if (!trash.getGlobalVisibleRect(trashRect)) return false

        val rvLocation = IntArray(2)
        rv.getLocationOnScreen(rvLocation)
        val itemLeft = (rvLocation[0] + view.left + view.translationX).toInt()
        val itemTop = (rvLocation[1] + view.top + view.translationY).toInt()
        val itemRect = Rect(itemLeft, itemTop, itemLeft + view.width, itemTop + view.height)

        val horizontalOverlap = kotlin.math.min(itemRect.right, trashRect.right) - kotlin.math.max(itemRect.left, trashRect.left)
        val verticalOverlap = kotlin.math.min(itemRect.bottom, trashRect.bottom) - kotlin.math.max(itemRect.top, trashRect.top)
        val overlapsEnough = horizontalOverlap > view.width * 0.24f && verticalOverlap > AppUiUtils.dp(context, 10)
        val bottomCenterInside = trashRect.contains(itemRect.centerX(), itemRect.bottom)
        val centerInside = trashRect.contains(itemRect.centerX(), itemRect.centerY())
        return overlapsEnough || bottomCenterInside || centerInside
    }

    private fun isPointOnTrash(rawX: Int, rawY: Int): Boolean {
        val trash = trashZone ?: return false
        if (trash.visibility != View.VISIBLE || trash.alpha <= 0f) return false
        val trashRect = Rect()
        return trash.getGlobalVisibleRect(trashRect) && trashRect.contains(rawX, rawY)
    }

    private fun maybeAutoScroll(draggedView: View) {
        val rv = recyclerView ?: return
        val scrollView = findParentScrollView(rv) ?: return
        val scrollRect = Rect()
        if (!scrollView.getGlobalVisibleRect(scrollRect)) return

        val rvLocation = IntArray(2)
        rv.getLocationOnScreen(rvLocation)
        val draggedTop = rvLocation[1] + draggedView.top + draggedView.translationY
        val draggedBottom = draggedTop + draggedView.height

        val edge = AppUiUtils.dp(context, 86)
        val minStep = AppUiUtils.dp(context, 10)
        val maxStep = AppUiUtils.dp(context, 34)

        when {
            draggedTop < scrollRect.top + edge -> {
                val distance = (scrollRect.top + edge - draggedTop).coerceAtLeast(0f)
                val step = (minStep + distance / edge * (maxStep - minStep)).toInt().coerceAtMost(maxStep)
                scrollView.scrollBy(0, -step)
            }
            draggedBottom > scrollRect.bottom - edge -> {
                val distance = (draggedBottom - (scrollRect.bottom - edge)).coerceAtLeast(0f)
                val step = (minStep + distance / edge * (maxStep - minStep)).toInt().coerceAtMost(maxStep)
                scrollView.scrollBy(0, step)
            }
        }
    }

    private fun findParentScrollView(view: View?): ScrollView? {
        var parent = view?.parent
        while (parent is View) {
            if (parent is ScrollView) return parent
            parent = parent.parent
        }
        return null
    }


    private fun updateRecyclerHeight() {
        val rv = recyclerView ?: return
        val gridAdapter = adapter ?: return
        val categoryCount = gridAdapter.categoryCount()
        if (categoryCount <= 0) {
            rv.layoutParams = rv.layoutParams.apply { height = 0 }
            rv.requestLayout()
            return
        }

        val tileHeight = AppUiUtils.dp(context, 122)
        val tileBottom = AppUiUtils.dp(context, 10)
        val categoryRows = ((categoryCount + columns - 1) / columns).coerceAtLeast(1)
        var desiredHeight = categoryRows * (tileHeight + tileBottom)

        gridAdapter.expandedCategoryOrNull()?.let { expanded ->
            desiredHeight += estimateExpandedPanelHeight(expanded)
        }

        // Pequeño colchón para evitar que la última fila quede parcialmente fuera del área medida.
        desiredHeight += AppUiUtils.dp(context, 8)

        val lp = rv.layoutParams ?: LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            desiredHeight
        )
        if (lp.height != desiredHeight) {
            lp.height = desiredHeight
            rv.layoutParams = lp
            rv.requestLayout()
        }
    }

    private fun estimateExpandedPanelHeight(category: CategoryProManager.CategoryUiModel): Int {
        val paddingVertical = AppUiUtils.dp(context, 28)
        val headerHeight = AppUiUtils.dp(context, 46)
        val spacer = AppUiUtils.dp(context, 12)
        val bottomMargin = AppUiUtils.dp(context, 10)
        val contentHeight = if (category.apps.isEmpty()) {
            AppUiUtils.dp(context, 58)
        } else {
            val appRows = ((category.apps.size + 3) / 4).coerceAtLeast(1)
            appRows * (AppUiUtils.dp(context, 82) + AppUiUtils.dp(context, 10))
        }
        return paddingVertical + headerHeight + spacer + contentHeight + bottomMargin + AppUiUtils.dp(context, 6)
    }

    private fun toggleExpandedCategory(category: CategoryProManager.CategoryUiModel) {
        val newId = if (expandedCategoryId == category.id) null else category.id
        expandedCategoryId = newId
        adapter?.setExpandedId(newId)
    }

    private fun expandedPanel(category: CategoryProManager.CategoryUiModel): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = UiConstants.SURFACE_ALT,
                radiusDp = 24,
                strokeColor = UiConstants.BORDER,
                strokeWidthDp = 1
            )
            setPadding(
                AppUiUtils.dp(context, 14),
                AppUiUtils.dp(context, 14),
                AppUiUtils.dp(context, 14),
                AppUiUtils.dp(context, 14)
            )
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = AppUiUtils.dp(context, 10)
            }

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL

                val iconSpec = CategoryIconResolver.resolve(category.displayName)
                addView(FrameLayout(context).apply {
                    background = AppUiUtils.roundedDrawable(context, UiConstants.ACCENT_SOFT, 16, UiConstants.BORDER, 1)
                    layoutParams = LinearLayout.LayoutParams(AppUiUtils.dp(context, 46), AppUiUtils.dp(context, 46)).apply {
                        rightMargin = AppUiUtils.dp(context, 12)
                    }
                    addView(ImageView(context).apply {
                        setImageResource(iconSpec.iconRes)
                        setColorFilter(iconSpec.tint)
                        layoutParams = FrameLayout.LayoutParams(AppUiUtils.dp(context, 27), AppUiUtils.dp(context, 27), Gravity.CENTER)
                    })
                })

                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(context).apply {
                        text = category.displayName
                        textSize = 17f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(UiConstants.TEXT_PRIMARY)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        includeFontPadding = false
                    })
                    addView(TextView(context).apply {
                        text = if (category.apps.size == 1) "1 app" else "${category.apps.size} apps"
                        textSize = 12.5f
                        setTextColor(UiConstants.TEXT_SECONDARY)
                        includeFontPadding = false
                        setPadding(0, AppUiUtils.dp(context, 5), 0, 0)
                    })
                })

                addView(headerAction("Renombrar") {
                    renameCategory(category)
                })

                addView(headerAction("Cerrar") {
                    expandedCategoryId = null
                    adapter?.setExpandedId(null)
                })
            })

            addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AppUiUtils.dp(context, 12))
            })

            if (category.apps.isEmpty()) {
                addView(AppUiUtils.miniEmpty(context, "Esta categoría no tiene apps seleccionadas."))
            } else {
                addView(LauncherUiFactory.expandedAppsGrid(
                    context = context,
                    apps = category.apps,
                    columns = 4,
                    iconSizeDp = 36,
                    tileHeightDp = 82,
                    horizontalGapDp = 8,
                    bottomGapDp = 10,
                    closeAfterLaunch = null,
                    onAppLongPress = onAppLongPress
                ) { app ->
                    onAppClick(app)
                })
            }
        }
    }

    private fun animatePanel(view: View) {
        view.alpha = 0f
        view.translationY = -AppUiUtils.dp(context, 8).toFloat()
        view.post {
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(UiConstants.EXPAND_DURATION_MS)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
        }
    }

    private fun trashTarget(): TextView {
        return TextView(context).apply {
            text = "Mantén y arrastra aquí para eliminar"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(UiConstants.TEXT_SECONDARY)
            includeFontPadding = false
            visibility = View.GONE
            alpha = 0f
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = UiConstants.SURFACE_ALT,
                radiusDp = 20,
                strokeColor = UiConstants.BORDER,
                strokeWidthDp = 1
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                AppUiUtils.dp(context, 54)
            ).apply {
                topMargin = AppUiUtils.dp(context, 4)
                bottomMargin = AppUiUtils.dp(context, 8)
            }
            isClickable = false
            isFocusable = false
        }
    }

    private fun ensureTrashTarget(): TextView {
        trashZone?.let { return it }
        val external = trashOverlayProvider?.invoke()
        if (external != null) {
            trashZone = external
            return external
        }

        val fallback = trashTarget()
        trashZone = fallback
        root?.addView(fallback)
        return fallback
    }

    private fun setTrashActive(active: Boolean, hot: Boolean = false) {
        val trash = if (active) ensureTrashTarget() else trashZone ?: return
        trash.apply {
            animate().cancel()
            clearAnimation()
            visibility = if (active) View.VISIBLE else View.GONE
            alpha = if (active) 1f else 0f
            text = when {
                hot -> "Suelta para eliminar"
                active -> "Arrastra aquí para eliminar"
                else -> "Mantén y arrastra aquí para eliminar"
            }
            setTextColor(if (active) UiConstants.TEXT_PRIMARY else UiConstants.TEXT_SECONDARY)
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = when {
                    hot -> Color.parseColor("#66313D")
                    active -> Color.parseColor("#4B2630")
                    else -> UiConstants.SURFACE_ALT
                },
                radiusDp = 20,
                strokeColor = when {
                    hot -> Color.parseColor("#D07A88")
                    active -> Color.parseColor("#9E5864")
                    else -> UiConstants.BORDER
                },
                strokeWidthDp = 1
            )
            bringToFront()
            requestLayout()
        }
    }

    private fun currentCategories(): MutableList<CategoryProManager.CategoryUiModel> {
        return CategoryProManager.getVisibleCategories(context, allAppsProvider())
    }

    private fun renameCategory(category: CategoryProManager.CategoryUiModel) {
        val input = EditText(context).apply {
            setText(category.displayName)
            setSelection(text.length)
            textSize = 16f
            setSingleLine(true)
            setTextColor(UiConstants.TEXT_PRIMARY)
            setHintTextColor(UiConstants.TEXT_MUTED)
            background = AppUiUtils.roundedDrawable(context, UiConstants.SURFACE_ALT, 14, UiConstants.BORDER, 1)
            setPadding(AppUiUtils.dp(context, 12), AppUiUtils.dp(context, 8), AppUiUtils.dp(context, 12), AppUiUtils.dp(context, 8))
        }

        val wrapper = FrameLayout(context).apply {
            setPadding(AppUiUtils.dp(context, 4), AppUiUtils.dp(context, 8), AppUiUtils.dp(context, 4), 0)
            addView(input)
        }

        AlertDialog.Builder(context)
            .setTitle("Renombrar categoría")
            .setView(wrapper)
            .setNegativeButton("Cancelar", null)
            .setNeutralButton("Restaurar") { _, _ ->
                CategoryProManager.renameCategory(context, category.id, category.originalName)
                expandedCategoryId = category.id
                render()
            }
            .setPositiveButton("Guardar") { _, _ ->
                val value = input.text?.toString()?.trim().orEmpty()
                if (value.isNotBlank()) {
                    CategoryProManager.renameCategory(context, category.id, value)
                    expandedCategoryId = category.id
                    render()
                }
            }
            .show()

        input.post {
            input.requestFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun confirmDelete(category: CategoryProManager.CategoryUiModel) {
        cleanupCategoryDrag(persistOrder = false)
        forceHideTrashOverlay()
        val message = if (category.isCustom) {
            "Se eliminará la categoría personalizada y su selección de apps."
        } else {
            "Se ocultará esta categoría automática. Puedes restaurar todo con Restablecer."
        }
        AlertDialog.Builder(context)
            .setTitle("Eliminar ${category.displayName}")
            .setMessage(message)
            .setNegativeButton("Cancelar") { _, _ ->
                forceHideTrashOverlay()
            }
            .setPositiveButton(if (category.isCustom) "Eliminar" else "Ocultar") { _, _ ->
                forceHideTrashOverlay()
                expandedCategoryId = null
                CategoryProManager.deleteOrHide(context, category)
                render()
                root?.post { forceHideTrashOverlay() }
            }
            .show()
            .setOnDismissListener {
                deleteConfirmationPending = false
                forceHideTrashOverlay()
            }
    }

    private fun confirmReset() {
        AlertDialog.Builder(context)
            .setTitle("Restablecer categorías")
            .setMessage("Se restaurará el orden, nombres, categorías ocultas y categorías personalizadas.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Restablecer") { _, _ ->
                expandedCategoryId = null
                CategoryProManager.resetAll(context)
                render()
            }
            .show()
    }

    private sealed class DisplayItem {
        data class Category(val category: CategoryProManager.CategoryUiModel) : DisplayItem()
        data class Panel(val category: CategoryProManager.CategoryUiModel) : DisplayItem()
    }

    private inner class CategoryGridAdapter(
        private val items: MutableList<CategoryProManager.CategoryUiModel>,
        expandedId: String?,
        private val onCategoryClick: (CategoryProManager.CategoryUiModel) -> Unit,
        private val onStartDrag: (CategoryHolder, CategoryProManager.CategoryUiModel) -> Unit,
        private val onOrderChanged: (List<CategoryProManager.CategoryUiModel>) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var expandedId: String? = expandedId
        private val displayItems = mutableListOf<DisplayItem>()

        init {
            setHasStableIds(true)
            rebuildDisplay()
        }

        override fun getItemViewType(position: Int): Int {
            return when (displayItems[position]) {
                is DisplayItem.Category -> VIEW_CATEGORY
                is DisplayItem.Panel -> VIEW_PANEL
            }
        }

        override fun getItemId(position: Int): Long {
            return when (val item = displayItems.getOrNull(position)) {
                is DisplayItem.Category -> item.category.id.hashCode().toLong()
                is DisplayItem.Panel -> ("panel_" + item.category.id).hashCode().toLong()
                null -> RecyclerView.NO_ID
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == VIEW_CATEGORY) {
                createCategoryHolder(parent)
            } else {
                PanelHolder(FrameLayout(parent.context).apply {
                    layoutParams = RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT,
                        RecyclerView.LayoutParams.WRAP_CONTENT
                    )
                })
            }
        }

        private fun createCategoryHolder(parent: ViewGroup): CategoryHolder {
            val card = FrameLayout(parent.context).apply {
                background = AppUiUtils.roundedDrawable(context, UiConstants.SURFACE, 22, UiConstants.BORDER, 1)
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    AppUiUtils.dp(context, 122)
                ).apply {
                    marginEnd = AppUiUtils.dp(context, 8)
                    bottomMargin = AppUiUtils.dp(context, 10)
                }
                isClickable = true
                isFocusable = true
            }

            val content = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(AppUiUtils.dp(context, 12), AppUiUtils.dp(context, 12), AppUiUtils.dp(context, 12), AppUiUtils.dp(context, 10))
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            }
            card.addView(content)

            val icon = ImageView(parent.context).apply {
                layoutParams = LinearLayout.LayoutParams(AppUiUtils.dp(context, 36), AppUiUtils.dp(context, 36)).apply {
                    bottomMargin = AppUiUtils.dp(context, 12)
                }
            }
            content.addView(icon)

            val name = TextView(parent.context).apply {
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiConstants.TEXT_PRIMARY)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            content.addView(name)

            val detail = TextView(parent.context).apply {
                textSize = 12f
                setTextColor(UiConstants.TEXT_SECONDARY)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(0, AppUiUtils.dp(context, 6), 0, 0)
            }
            content.addView(detail)

            return CategoryHolder(card, icon, name, detail)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = displayItems[position]) {
                is DisplayItem.Category -> bindCategory(holder as CategoryHolder, item.category)
                is DisplayItem.Panel -> bindPanel(holder as PanelHolder, item.category)
            }
        }

        private fun bindCategory(holder: CategoryHolder, category: CategoryProManager.CategoryUiModel) {
            holder.boundCategoryId = category.id
            val icon = CategoryIconResolver.resolve(category.displayName)
            holder.icon.setImageResource(icon.iconRes)
            holder.icon.setColorFilter(icon.tint)
            holder.name.text = category.displayName
            holder.detail.text = if (category.apps.size == 1) "1 app" else "${category.apps.size} apps"
            val activeDrag = draggingCategoryId == category.id
            holder.itemView.alpha = if (activeDrag) 0.72f else 1f
            if (!activeDrag) {
                holder.itemView.scaleX = 1f
                holder.itemView.scaleY = 1f
                holder.itemView.translationX = 0f
                holder.itemView.translationY = 0f
                holder.itemView.elevation = 0f
            }
            holder.itemView.setOnClickListener { AnimationUtils.press(holder.itemView) { onCategoryClick(category) } }
            holder.itemView.setOnLongClickListener {
                onStartDrag(holder, category)
                true
            }
        }

        private fun bindPanel(holder: PanelHolder, category: CategoryProManager.CategoryUiModel) {
            holder.container.removeAllViews()
            val panel = expandedPanel(category)
            holder.container.addView(panel)
            animatePanel(panel)
            panel.post { updateRecyclerHeight() }
        }

        override fun getItemCount(): Int = displayItems.size

        fun setExpandedId(id: String?) {
            expandedId = id
            rebuildDisplay()
            notifyDataSetChanged()
            recyclerView?.post { updateRecyclerHeight() }
        }

        fun isPanelPosition(position: Int): Boolean {
            return displayItems.getOrNull(position) is DisplayItem.Panel
        }

        fun categoryById(id: String): CategoryProManager.CategoryUiModel? {
            return items.firstOrNull { it.id == id }
        }

        fun hasExpandedPanel(): Boolean = expandedId != null

        fun categoryCount(): Int = items.size

        fun expandedCategoryOrNull(): CategoryProManager.CategoryUiModel? {
            val id = expandedId ?: return null
            return items.firstOrNull { it.id == id }
        }

        fun moveCategoryByAdapterPosition(fromAdapterPosition: Int, toAdapterPosition: Int): Boolean {
            if (fromAdapterPosition == RecyclerView.NO_POSITION || toAdapterPosition == RecyclerView.NO_POSITION) return false
            if (fromAdapterPosition == toAdapterPosition) return false

            val fromItem = displayItems.getOrNull(fromAdapterPosition) as? DisplayItem.Category ?: return false
            val toItem = displayItems.getOrNull(toAdapterPosition) as? DisplayItem.Category ?: return false
            val from = items.indexOfFirst { it.id == fromItem.category.id }
            val to = items.indexOfFirst { it.id == toItem.category.id }
            if (from < 0 || to < 0 || from == to) return false

            val moved = items.removeAt(from)
            items.add(to, moved)
            categoryOrderDirty = true
            rebuildDisplay()
            notifyItemMoved(fromAdapterPosition, toAdapterPosition)
            recyclerView?.post { updateRecyclerHeight() }
            return true
        }

        fun persistOrder() {
            onOrderChanged(items)
        }

        private fun rebuildDisplay() {
            displayItems.clear()
            val panelId = expandedId
            if (panelId.isNullOrBlank()) {
                displayItems.addAll(items.map { DisplayItem.Category(it) })
                return
            }

            val expandedIndex = items.indexOfFirst { it.id == panelId }
            if (expandedIndex < 0) {
                displayItems.addAll(items.map { DisplayItem.Category(it) })
                return
            }

            val rowEndIndex = (((expandedIndex / columns) + 1) * columns - 1).coerceAtMost(items.lastIndex)
            items.forEachIndexed { index, category ->
                displayItems.add(DisplayItem.Category(category))
                if (index == rowEndIndex) {
                    items.firstOrNull { it.id == panelId }?.let { displayItems.add(DisplayItem.Panel(it)) }
                }
            }
        }

        inner class CategoryHolder(
            itemView: View,
            val icon: ImageView,
            val name: TextView,
            val detail: TextView
        ) : RecyclerView.ViewHolder(itemView) {
            var boundCategoryId: String? = null
        }

        inner class PanelHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container)
    }

    companion object {
        private const val VIEW_CATEGORY = 1
        private const val VIEW_PANEL = 2
    }
}
