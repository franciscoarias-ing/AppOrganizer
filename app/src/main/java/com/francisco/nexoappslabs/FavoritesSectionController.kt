package com.francisco.nexoappslabs

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Componente reutilizable para la sección "Favoritos rápidos".
 *
 * Centraliza la lógica que antes estaba duplicada entre HomeFragment y CompactLauncherActivity:
 * - Header con acción Editar/Cerrar.
 * - Render de favoritos vacíos/con apps.
 * - Editor inline con búsqueda.
 * - Animación de apertura/cierre.
 * - Ocultamiento de teclado al cerrar.
 *
 * La diferencia visual entre Home y Compact se controla mediante [mode].
 */
class FavoritesSectionController(
    private val context: Context,
    private val inflater: LayoutInflater,
    private val allAppsProvider: () -> List<InstalledApp>,
    private val mode: Mode,
    private val displayLimit: Int,
    private val maxFavorites: Int = UiConstants.MAX_FAVORITES,
    private val closeAfterLaunch: (() -> Unit)? = null,
    private val bottomMarginDp: Int = 12,
    private val onAppLongPress: ((InstalledApp) -> Unit)? = null
) {

    enum class Mode {
        HOME,
        COMPACT
    }

    private lateinit var rowHost: LinearLayout
    private lateinit var editorHost: FrameLayout
    private lateinit var actionText: TextView

    private var isEditorExpanded = false
    private var editorAdapter: FavoriteEditorAdapter? = null
    private var homeFavoritesAdapter: QuickFavoriteAdapter? = null
    private var homeFavoriteTouchHelper: ItemTouchHelper? = null
    private var favoriteTrashZone: TextView? = null
    private var draggingFavoritePackage: String? = null

    fun addTo(root: LinearLayout) {
        root.addView(buildHeader())

        rowHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(rowHost)

        if (mode == Mode.HOME) {
            root.addView(favoriteTrashTarget().also { favoriteTrashZone = it })
        }

        editorHost = FrameLayout(context).apply {
            visibility = View.GONE
            alpha = 0f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0
            ).apply {
                bottomMargin = AppUiUtils.dp(context, bottomMarginDp)
            }
        }
        root.addView(editorHost)

        refresh()
    }

    fun refresh() {
        if (!::rowHost.isInitialized) return

        rowHost.removeAllViews()

        val favoritePackages = FavoritesManager.getFavoritePackageList(context)
        val appsByPackage = allAppsProvider().associateBy { it.packageName }
        val favoriteApps = favoritePackages
            .mapNotNull { appsByPackage[it] }
            .take(displayLimit)

        if (favoriteApps.isEmpty()) {
            rowHost.addView(emptyFavoritesView())
            return
        }

        rowHost.addView(
            when (mode) {
                Mode.HOME -> homeFavoritesRow(favoriteApps)
                Mode.COMPACT -> compactFavoritesRow(favoriteApps)
            }
        )
    }

    fun collapse() {
        if (!isEditorExpanded || !::editorHost.isInitialized) return

        val searchInput = editorHost.findViewById<EditText>(R.id.editSearchFavorites)
        searchInput?.clearFocus()
        searchInput?.let { hideKeyboard(it) }

        isEditorExpanded = false
        actionText.text = if (mode == Mode.HOME) "Agregar" else "Editar"

        val startHeight = editorHost.height

        ValueAnimator.ofInt(startHeight, 0).apply {
            duration = UiConstants.COLLAPSE_DURATION_MS
            interpolator = AccelerateDecelerateInterpolator()

            addUpdateListener { animator ->
                val value = animator.animatedValue as Int

                editorHost.layoutParams = editorHost.layoutParams.apply {
                    height = value
                }

                editorHost.alpha = 1f - animator.animatedFraction
                editorHost.translationY = -AppUiUtils.dp(context, 8).toFloat() * animator.animatedFraction
            }

            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        editorHost.visibility = View.GONE
                        editorHost.alpha = 0f
                        editorHost.translationY = 0f
                        editorHost.layoutParams = editorHost.layoutParams.apply {
                            height = 0
                        }
                    }
                }
            )

            start()
        }
    }

    private fun buildHeader(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                0,
                if (mode == Mode.COMPACT) AppUiUtils.dp(context, 12) else 0,
                0,
                AppUiUtils.dp(context, 10)
            )

            addView(
                TextView(context).apply {
                    text = "Favoritos rápidos"
                    textSize = 18f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (mode == Mode.HOME) Color.WHITE else UiConstants.TEXT_PRIMARY)
                    includeFontPadding = false
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }
            )

            actionText = TextView(context).apply {
                text = if (mode == Mode.HOME) "Agregar" else "Editar"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiConstants.ACCENT)
                includeFontPadding = false
                gravity = Gravity.CENTER
                background = if (mode == Mode.HOME) LauncherUiFactory.pillBackground(context) else null
                setPadding(
                    AppUiUtils.dp(context, 12),
                    if (mode == Mode.HOME) 0 else AppUiUtils.dp(context, 6),
                    AppUiUtils.dp(context, if (mode == Mode.HOME) 12 else 0),
                    if (mode == Mode.HOME) 0 else AppUiUtils.dp(context, 6)
                )
                if (mode == Mode.HOME) {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        AppUiUtils.dp(context, UiConstants.HEADER_BUTTON_HEIGHT_DP)
                    ).apply { marginStart = AppUiUtils.dp(context, 8) }
                }
                setOnClickListener {
                    toggleEditor()
                }
            }

            addView(actionText)
        }
    }

    private fun emptyFavoritesView(): View {
        return when (mode) {
            Mode.HOME -> AppUiUtils.miniEmpty(
                context,
                "Agrega tus apps favoritas desde Editar."
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = AppUiUtils.dp(context, 12)
                }
            }

            Mode.COMPACT -> TextView(context).apply {
                text = "Agrega tus apps favoritas desde Editar."
                textSize = 13f
                setTextColor(UiConstants.TEXT_SECONDARY)
                setPadding(0, AppUiUtils.dp(context, 4), 0, AppUiUtils.dp(context, 8))
            }
        }
    }

    private fun homeFavoritesRow(apps: List<InstalledApp>): RecyclerView {
        val recyclerView = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(
                context,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            overScrollMode = RecyclerView.OVER_SCROLL_NEVER
            isNestedScrollingEnabled = false
            itemAnimator = null
            setPadding(0, 0, AppUiUtils.dp(context, 6), 0)
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                AppUiUtils.dp(context, UiConstants.HOME_FAVORITE_TILE_HEIGHT_DP + 18)
            ).apply {
                bottomMargin = AppUiUtils.dp(context, 8)
            }
        }

        val quickAdapter = QuickFavoriteAdapter(
            apps = apps.toMutableList(),
            onAppClick = { app ->
                RecentAppsManager.registerAppOpen(context, app)
                AppLauncher.openApp(context, app.packageName, app.name)
                closeAfterLaunch?.invoke()
            },
            onStartDrag = { holder ->
                val app = homeFavoritesAdapter?.appAt(holder.bindingAdapterPosition)
                if (app != null) {
                    draggingFavoritePackage = app.packageName
                    setFavoriteTrashActive(true)
                    homeFavoriteTouchHelper?.startDrag(holder)
                }
            }
        )

        homeFavoritesAdapter = quickAdapter
        recyclerView.adapter = quickAdapter

        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false
            override fun isItemViewSwipeEnabled(): Boolean = false

            override fun onMove(
                recyclerView: RecyclerView,
                source: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                quickAdapter.move(source.bindingAdapterPosition, target.bindingAdapterPosition)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                val packageName = draggingFavoritePackage
                val droppedOnTrash = isFavoriteDroppedOnTrash(viewHolder.itemView)
                draggingFavoritePackage = null
                setFavoriteTrashActive(false)

                if (droppedOnTrash && packageName != null) {
                    FavoritesManager.removeFavorite(context, packageName)
                    refresh()
                    editorAdapter?.refreshFavoritesState()
                    return
                }

                FavoritesManager.replaceFavorites(context, quickAdapter.currentPackages())
                editorAdapter?.refreshFavoritesState()
            }
        })
        homeFavoriteTouchHelper = helper
        helper.attachToRecyclerView(recyclerView)
        return recyclerView
    }

    private fun compactFavoritesRow(apps: List<InstalledApp>): View {
        return LauncherUiFactory.compactAppRow(
            context = context,
            apps = apps,
            closeAfterLaunch = closeAfterLaunch,
            onAppLongPress = onAppLongPress
        )
    }

    private fun toggleEditor() {
        if (isEditorExpanded) {
            collapse()
        } else {
            expand()
        }
    }

    private fun expand() {
        if (isEditorExpanded) return

        ensureEditorBuilt()

        isEditorExpanded = true
        actionText.text = "Cerrar"

        editorHost.visibility = View.VISIBLE
        editorHost.alpha = 0f
        editorHost.translationY = -AppUiUtils.dp(context, 8).toFloat()

        val parentWidth = (editorHost.parent as? View)?.width
            ?: context.resources.displayMetrics.widthPixels

        editorHost.measure(
            View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )

        val targetHeight = editorHost.measuredHeight.coerceAtLeast(
            AppUiUtils.dp(context, 360)
        )

        editorHost.layoutParams = editorHost.layoutParams.apply {
            height = 0
        }

        ValueAnimator.ofInt(0, targetHeight).apply {
            duration = UiConstants.EXPAND_DURATION_MS
            interpolator = AccelerateDecelerateInterpolator()

            addUpdateListener { animator ->
                val value = animator.animatedValue as Int

                editorHost.layoutParams = editorHost.layoutParams.apply {
                    height = value
                }

                editorHost.alpha = animator.animatedFraction
                editorHost.translationY =
                    -AppUiUtils.dp(context, 8).toFloat() * (1f - animator.animatedFraction)
            }

            start()
        }
    }

    private fun ensureEditorBuilt() {
        if (editorHost.childCount > 0) return

        val editorView = inflater.inflate(
            R.layout.layout_inline_favorites_editor,
            editorHost,
            false
        )

        val btnCollapse = editorView.findViewById<FrameLayout>(R.id.btnCollapseFavoritesEditor)
        val searchInput = editorView.findViewById<EditText>(R.id.editSearchFavorites)
        val recyclerApps = editorView.findViewById<RecyclerView>(R.id.recyclerFavoriteEditorApps)

        var orderTouchHelper: androidx.recyclerview.widget.ItemTouchHelper? = null

        val adapter = FavoriteEditorAdapter(
            allApps = appsForEditor(),
            maxFavorites = maxFavorites,
            onLimitReached = {
                android.widget.Toast.makeText(
                    context,
                    "Puedes tener hasta $maxFavorites favoritos.",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            onStartDrag = { holder ->
                orderTouchHelper?.startDrag(holder)
            },
            onFavoriteChanged = {
                refresh()
                editorAdapter?.refreshFavoritesState()
            }
        )

        editorAdapter = adapter

        recyclerApps.apply {
            layoutManager = LinearLayoutManager(context)
            this.adapter = adapter
            overScrollMode = RecyclerView.OVER_SCROLL_IF_CONTENT_SCROLLS
            isNestedScrollingEnabled = true
        }

        orderTouchHelper = FavoriteOrderManager.attachToRecyclerView(
            recyclerView = recyclerApps,
            adapter = adapter,
            context = context,
            onOrderChanged = {
                refresh()
                editorAdapter?.refreshFavoritesState()
            }
        )

        recyclerApps.setOnTouchListener { view, event ->
            view.parent.requestDisallowInterceptTouchEvent(true)

            if (
                event.action == MotionEvent.ACTION_UP ||
                event.action == MotionEvent.ACTION_CANCEL
            ) {
                view.parent.requestDisallowInterceptTouchEvent(false)
            }

            false
        }

        searchInput.addTextChangedListener(
            DebouncedTextWatcher(150L) { value ->
                adapter.filter(value)
            }
        )

        btnCollapse.setOnClickListener {
            collapse()
        }

        editorHost.addView(
            editorView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }


    private fun favoriteTrashTarget(): TextView {
        return TextView(context).apply {
            text = "Mantén y arrastra aquí para quitar"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(UiConstants.TEXT_SECONDARY)
            includeFontPadding = false
            visibility = View.GONE
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = UiConstants.SURFACE_ALT,
                radiusDp = 20,
                strokeColor = UiConstants.BORDER,
                strokeWidthDp = 1
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                AppUiUtils.dp(context, 46)
            ).apply {
                bottomMargin = AppUiUtils.dp(context, 10)
            }
        }
    }

    private fun setFavoriteTrashActive(active: Boolean) {
        favoriteTrashZone?.apply {
            visibility = if (active) View.VISIBLE else View.GONE
            text = if (active) "Suelta aquí para quitar de favoritos" else "Mantén y arrastra aquí para quitar"
            setTextColor(if (active) UiConstants.TEXT_PRIMARY else UiConstants.TEXT_SECONDARY)
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = if (active) android.graphics.Color.parseColor("#4B2630") else UiConstants.SURFACE_ALT,
                radiusDp = 20,
                strokeColor = if (active) android.graphics.Color.parseColor("#9E5864") else UiConstants.BORDER,
                strokeWidthDp = 1
            )
        }
    }

    private fun isFavoriteDroppedOnTrash(view: View): Boolean {
        val trash = favoriteTrashZone ?: return false
        if (trash.visibility != View.VISIBLE) return false
        val trashRect = android.graphics.Rect()
        val itemRect = android.graphics.Rect()
        trash.getGlobalVisibleRect(trashRect)
        view.getGlobalVisibleRect(itemRect)
        return android.graphics.Rect.intersects(trashRect, itemRect)
    }

    private fun appsForEditor(): List<InstalledApp> {
        val allApps = allAppsProvider()
        val appsByPackage = allApps.associateBy { it.packageName }
        val favoritePackages = FavoritesManager.getFavoritePackageList(context)

        val favoriteApps = favoritePackages.mapNotNull { appsByPackage[it] }
        val remainingApps = allApps
            .filterNot { it.packageName in favoritePackages }
            .sortedBy { it.name.lowercase() }

        return favoriteApps + remainingApps
    }

    private fun hideKeyboard(view: View) {
        val inputMethodManager =
            context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        inputMethodManager?.hideSoftInputFromWindow(view.windowToken, 0)
    }
    private class QuickFavoriteAdapter(
        private val apps: MutableList<InstalledApp>,
        private val onAppClick: (InstalledApp) -> Unit,
        private val onStartDrag: (RecyclerView.ViewHolder) -> Unit
    ) : RecyclerView.Adapter<QuickFavoriteAdapter.Holder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val card = FrameLayout(parent.context).apply {
                isClickable = true
                isFocusable = true
                background = AppUiUtils.roundedDrawable(
                    context = parent.context,
                    color = UiConstants.SURFACE,
                    radiusDp = 20,
                    strokeColor = UiConstants.BORDER,
                    strokeWidthDp = 1
                )
                layoutParams = RecyclerView.LayoutParams(
                    AppUiUtils.dp(parent.context, 88),
                    AppUiUtils.dp(parent.context, UiConstants.HOME_FAVORITE_TILE_HEIGHT_DP + 10)
                ).apply {
                    rightMargin = AppUiUtils.dp(parent.context, 9)
                }
            }

            val content = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(
                    AppUiUtils.dp(parent.context, 8),
                    AppUiUtils.dp(parent.context, 8),
                    AppUiUtils.dp(parent.context, 8),
                    AppUiUtils.dp(parent.context, 7)
                )
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }

            val icon = ImageView(parent.context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    AppUiUtils.dp(parent.context, UiConstants.HOME_FAVORITE_ICON_SIZE_DP + 2),
                    AppUiUtils.dp(parent.context, UiConstants.HOME_FAVORITE_ICON_SIZE_DP + 2)
                )
            }

            val name = TextView(parent.context).apply {
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setTextColor(UiConstants.TEXT_PRIMARY)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = AppUiUtils.dp(parent.context, 7) }
            }

            content.addView(icon)
            content.addView(name)
            card.addView(content)

            return Holder(card, icon, name)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = apps[position]
            holder.icon.setImageDrawable(app.icon)
            holder.name.text = app.name
            holder.itemView.alpha = 1f

            holder.itemView.setOnClickListener {
                AnimationUtils.press(holder.itemView) { onAppClick(app) }
            }
            holder.itemView.setOnLongClickListener {
                onStartDrag(holder)
                true
            }
        }

        override fun getItemCount(): Int = apps.size

        fun move(from: Int, to: Int) {
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return
            if (from !in apps.indices || to !in apps.indices || from == to) return
            java.util.Collections.swap(apps, from, to)
            notifyItemMoved(from, to)
        }

        fun appAt(position: Int): InstalledApp? {
            if (position == RecyclerView.NO_POSITION || position !in apps.indices) return null
            return apps[position]
        }

        fun currentPackages(): List<String> = apps.map { it.packageName }

        class Holder(
            itemView: View,
            val icon: ImageView,
            val name: TextView
        ) : RecyclerView.ViewHolder(itemView)
    }


}
