package com.francisco.nexoappslabs.ui

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.francisco.nexoappslabs.AppActionsBottomSheet
import com.francisco.nexoappslabs.AppAdapter
import com.francisco.nexoappslabs.AppLauncher
import com.francisco.nexoappslabs.AppRepository
import com.francisco.nexoappslabs.AppSearchEngine
import com.francisco.nexoappslabs.AppUiUtils
import com.francisco.nexoappslabs.FavoritesSectionController
import com.francisco.nexoappslabs.HiddenAppsBottomSheet
import com.francisco.nexoappslabs.HomeCategorySectionController
import com.francisco.nexoappslabs.InstalledApp
import com.francisco.nexoappslabs.LauncherUiFactory
import com.francisco.nexoappslabs.QuickActionsBar
import com.francisco.nexoappslabs.RecentAppsManager
import com.francisco.nexoappslabs.SmartRecentAppsManager
import com.francisco.nexoappslabs.UiConstants
import com.francisco.nexoappslabs.UsageStatsHelper

class HomeFragment : Fragment() {

    private lateinit var allApps: List<InstalledApp>
    private var lastPermissionState: Boolean? = null
    private var favoritesController: FavoritesSectionController? = null
    private var categoryController: HomeCategorySectionController? = null
    private var recentAdapter: AppAdapter? = null
    private var recentRecyclerView: RecyclerView? = null
    private var recentEmptyView: View? = null
    private var lastRecentPackages: List<String> = emptyList()
    private var initialCategoryToOpen: String? = null
    private var suppressSearchFocus: Boolean = false
    private var normalContentHost: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initialCategoryToOpen = arguments?.getString(ARG_OPEN_CATEGORY)?.takeIf { it.isNotBlank() }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        allApps = AppRepository.getAppsFast(requireContext())
        lastPermissionState = UsageStatsHelper.hasUsageStatsPermission(requireContext())

        val recentApps = SmartRecentAppsManager.getRecentApps(
            context = requireContext(),
            allApps = allApps,
            limit = UiConstants.HOME_RECENT_LIMIT,
            daysBack = 7
        )

        val screenFrame = FrameLayout(requireContext()).apply {
            setBackgroundColor(UiConstants.BACKGROUND)
        }

        val scroll = ScrollView(requireContext()).apply {
            setBackgroundColor(UiConstants.BACKGROUND)
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = true
        }

        val root = LauncherUiFactory.screenRoot(requireContext()).apply {
            setBackgroundColor(UiConstants.BACKGROUND)
        }

        val categoryTrashOverlay = buildCategoryTrashOverlay()

        val normalContent = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
        }
        normalContentHost = normalContent

        val searchContent = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        lateinit var searchEditText: EditText
        var isSearchMode = false
        var ignoreSearchChange = false
        lateinit var backCallback: OnBackPressedCallback

        fun renderSearchResults(query: String) {
            if (ignoreSearchChange) return

            searchContent.removeAllViews()

            val cleanQuery = query.trim()
            searchContent.addView(
                AppUiUtils.sectionRow(
                    requireContext(),
                    if (cleanQuery.isBlank()) "Todas las apps" else "Resultados",
                    "Volver",
                    0,
                    8
                ) {
                    if (isSearchMode) {
                        suppressSearchFocus = true
                        ignoreSearchChange = true
                        searchEditText.setText("")
                        ignoreSearchChange = false

                        searchContent.removeAllViews()
                        searchContent.visibility = View.GONE
                        normalContent.visibility = View.VISIBLE

                        hideKeyboard(searchEditText)
                        searchEditText.clearFocus()

                        isSearchMode = false
                        backCallback.isEnabled = false

                        searchEditText.postDelayed({
                            suppressSearchFocus = false
                        }, 300L)
                    }
                }
            )

            val results = AppSearchEngine.search(allApps, cleanQuery)

            searchContent.addView(
                LauncherUiFactory.emptyText(
                    context = requireContext(),
                    textValue = if (cleanQuery.isBlank()) {
                        "Mostrando todas las apps (${results.size})"
                    } else {
                        "Coincidencias encontradas (${results.size})"
                    },
                    bottomPaddingDp = 8
                )
            )

            if (results.isEmpty()) {
                searchContent.addView(
                    AppUiUtils.miniEmpty(requireContext(), "No se encontraron apps.")
                )
                return
            }

            searchContent.addView(
                LauncherUiFactory.expandedAppsGrid(
                    context = requireContext(),
                    apps = results,
                    columns = 4,
                    iconSizeDp = 36,
                    tileHeightDp = 78,
                    horizontalGapDp = 8,
                    bottomGapDp = 10,
                    closeAfterLaunch = null,
                    onAppLongPress = { app -> showAppActions(app) }
                ) { app ->
                    RecentAppsManager.registerAppOpen(requireContext(), app)
                    AppLauncher.openApp(requireContext(), app.packageName, app.name)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = AppUiUtils.dp(requireContext(), 8)
                        bottomMargin = AppUiUtils.dp(requireContext(), 24)
                    }
                }
            )
        }

        fun exitSearchMode() {
            if (!isSearchMode) return

            suppressSearchFocus = true
            ignoreSearchChange = true
            searchEditText.setText("")
            ignoreSearchChange = false

            searchContent.removeAllViews()
            searchContent.visibility = View.GONE
            normalContent.visibility = View.VISIBLE

            hideKeyboard(searchEditText)
            searchEditText.clearFocus()

            isSearchMode = false
            backCallback.isEnabled = false

            searchEditText.postDelayed({
                suppressSearchFocus = false
            }, 300L)
        }

        fun enterSearchMode(shouldShowKeyboard: Boolean = true) {
            favoritesController?.collapse()
            categoryController?.collapseCurrent()

            isSearchMode = true
            backCallback.isEnabled = true

            normalContent.visibility = View.GONE
            searchContent.visibility = View.VISIBLE

            renderSearchResults(searchEditText.text?.toString().orEmpty())

            if (shouldShowKeyboard) {
                showKeyboard(searchEditText)
            }
        }

        backCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                exitSearchMode()
            }
        }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            backCallback
        )

        root.addView(
            buildHomeHeader(
                onShowAllApps = {
                    enterSearchMode(shouldShowKeyboard = true)
                },
                onShowHiddenApps = {
                    HiddenAppsBottomSheet.show(requireContext()) {
                        reloadHome()
                    }
                }
            )
        )

        searchEditText = AppUiUtils.searchBoxDebounced(
            context = requireContext(),
            hintValue = "Buscar apps...",
            delayMs = 150L
        ) { query ->
            if (suppressSearchFocus) return@searchBoxDebounced
            if (!isSearchMode) {
                enterSearchMode(shouldShowKeyboard = false)
            } else {
                renderSearchResults(query)
            }
        }

        searchEditText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && !isSearchMode && !suppressSearchFocus) {
                enterSearchMode(shouldShowKeyboard = false)
            }
        }

        root.addView(searchEditText)
        root.addView(normalContent)
        root.addView(searchContent)

        addRecentSection(normalContent, recentApps)
        addFavoritesSection(normalContent)
        addCategorySection(normalContent, categoryTrashOverlay)

        initialCategoryToOpen?.let { categoryName ->
            root.post {
                categoryController?.openCategory(categoryName)
                initialCategoryToOpen = null
            }
        }

        scroll.addView(root)
        screenFrame.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        screenFrame.addView(categoryTrashOverlay)
        categoryTrashOverlay.bringToFront()
        refreshAppsInBackground()
        return screenFrame
    }

    override fun onDestroyView() {
        categoryController?.collapseCurrent()
        favoritesController = null
        categoryController = null
        recentAdapter = null
        recentRecyclerView = null
        recentEmptyView = null
        normalContentHost = null
        suppressSearchFocus = false
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()

        val currentPermissionState = UsageStatsHelper.hasUsageStatsPermission(requireContext())
        if (lastPermissionState != currentPermissionState) {
            lastPermissionState = currentPermissionState
        }

        refreshRecentApps()
    }

    private fun buildCategoryTrashOverlay(): TextView {
        return TextView(requireContext()).apply {
            text = "Arrastra aquí para eliminar"
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(UiConstants.TEXT_PRIMARY)
            includeFontPadding = false
            visibility = View.GONE
            alpha = 0f
            background = AppUiUtils.roundedDrawable(
                context = requireContext(),
                color = Color.parseColor("#4B2630"),
                radiusDp = 20,
                strokeColor = Color.parseColor("#9E5864"),
                strokeWidthDp = 1
            )
            isClickable = false
            isFocusable = false
            isEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                AppUiUtils.dp(requireContext(), 58),
                Gravity.BOTTOM
            ).apply {
                leftMargin = AppUiUtils.dp(requireContext(), 14)
                rightMargin = AppUiUtils.dp(requireContext(), 14)
                bottomMargin = AppUiUtils.dp(requireContext(), 18)
            }
        }
    }

    private fun buildHomeHeader(
        onShowAllApps: () -> Unit,
        onShowHiddenApps: () -> Unit
    ): LinearLayout {
        fun headerPill(textValue: String, onClick: () -> Unit): TextView {
            return TextView(requireContext()).apply {
                text = textValue
                textSize = 13f
                setTextColor(UiConstants.ACCENT)
                gravity = Gravity.CENTER
                includeFontPadding = false
                isClickable = true
                isFocusable = true
                background = LauncherUiFactory.pillBackground(requireContext())
                setPadding(
                    AppUiUtils.dp(requireContext(), 12),
                    0,
                    AppUiUtils.dp(requireContext(), 12),
                    0
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    AppUiUtils.dp(requireContext(), UiConstants.HEADER_BUTTON_HEIGHT_DP)
                ).apply {
                    marginStart = AppUiUtils.dp(requireContext(), 8)
                }
                setOnClickListener {
                    com.francisco.nexoappslabs.AnimationUtils.press(this) {
                        onClick()
                    }
                }
            }
        }

        return LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, AppUiUtils.dp(requireContext(), 10))

            addView(
                LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL

                    addView(
                        LauncherUiFactory.headerTitle(
                            context = requireContext(),
                            title = "Inicio"
                        )
                    )

                    addView(
                        QuickActionsBar.build(requireContext(), compact = true).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            )
                        }
                    )
                }
            )

            addView(
                LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL or Gravity.END
                    setPadding(0, AppUiUtils.dp(requireContext(), 10), 0, 0)

                    addView(
                        View(requireContext()).apply {
                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                        }
                    )

                    addView(headerPill("Ver todas las apps", onShowAllApps))
                    addView(headerPill("Ocultas", onShowHiddenApps))
                }
            )
        }
    }

    private fun refreshAppsInBackground() {
        AppRepository.refreshAppsInBackground(requireContext()) callback@{ updatedApps ->
            if (!isAdded) return@callback

            val oldPackages = allApps.map { it.packageName }
            val newPackages = updatedApps.map { it.packageName }
            if (oldPackages == newPackages) return@callback

            allApps = updatedApps
            refreshRecentApps()
            favoritesController?.refresh()
            categoryController?.refresh()
        }
    }

    private fun addRecentSection(root: LinearLayout, apps: List<InstalledApp>) {
        root.addView(
            LauncherUiFactory.sectionTitle(
                context = requireContext(),
                textValue = "Recientes",
                topPaddingDp = 0,
                bottomPaddingDp = 10
            )
        )

        lastRecentPackages = apps.map { it.packageName }

        recentEmptyView = AppUiUtils.miniEmpty(requireContext(), "Sin apps recientes por ahora.").apply {
            visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        }
        root.addView(recentEmptyView)

        recentAdapter = AppAdapter(
            apps = apps,
            mode = AppAdapter.Mode.RECENT,
            showAddFavorite = false,
            onAddFavoriteClick = null,
            onLongPress = { app -> showAppActions(app) }
        )

        recentRecyclerView = RecyclerView(requireContext()).apply {
            layoutManager = LinearLayoutManager(
                requireContext(),
                LinearLayoutManager.HORIZONTAL,
                false
            )
            adapter = recentAdapter
            overScrollMode = RecyclerView.OVER_SCROLL_NEVER
            isNestedScrollingEnabled = false
            setPadding(0, 0, AppUiUtils.dp(requireContext(), 6), 0)
            clipToPadding = false
            visibility = if (apps.isEmpty()) View.GONE else View.VISIBLE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                AppUiUtils.dp(requireContext(), UiConstants.HOME_RECENT_TILE_HEIGHT_DP + 4)
            ).apply {
                bottomMargin = AppUiUtils.dp(requireContext(), 12)
            }
        }
        root.addView(recentRecyclerView)
    }

    private fun refreshRecentApps() {
        if (!isAdded || recentAdapter == null) return

        val updatedRecentApps = SmartRecentAppsManager.getRecentApps(
            context = requireContext(),
            allApps = allApps,
            limit = UiConstants.HOME_RECENT_LIMIT,
            daysBack = 7
        )

        val updatedPackages = updatedRecentApps.map { it.packageName }
        if (updatedPackages == lastRecentPackages) return

        lastRecentPackages = updatedPackages
        recentAdapter?.updateApps(updatedRecentApps)
        recentEmptyView?.visibility = if (updatedRecentApps.isEmpty()) View.VISIBLE else View.GONE
        recentRecyclerView?.visibility = if (updatedRecentApps.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun addFavoritesSection(root: LinearLayout) {
        favoritesController = FavoritesSectionController(
            context = requireContext(),
            inflater = layoutInflater,
            allAppsProvider = { allApps },
            mode = FavoritesSectionController.Mode.HOME,
            displayLimit = UiConstants.MAX_FAVORITES,
            maxFavorites = UiConstants.MAX_FAVORITES,
            closeAfterLaunch = null,
            bottomMarginDp = 12,
            onAppLongPress = { app -> showAppActions(app) }
        ).also { controller ->
            controller.addTo(root)
        }
    }

    private fun addCategorySection(root: LinearLayout, trashOverlay: TextView) {
        categoryController = HomeCategorySectionController(
            context = requireContext(),
            allAppsProvider = { allApps },
            onAppClick = { app ->
                RecentAppsManager.registerAppOpen(requireContext(), app)
                AppLauncher.openApp(requireContext(), app.packageName, app.name)
            },
            onAppLongPress = { app -> showAppActions(app) },
            trashOverlayProvider = { trashOverlay }
        ).also { controller ->
            controller.addTo(root)
        }
    }

    fun openCategory(categoryName: String) {
        categoryController?.openCategory(categoryName)
    }

    private fun showAppActions(app: InstalledApp) {
        AppActionsBottomSheet.show(
            context = requireContext(),
            app = app,
            onFavoritesChanged = {
                favoritesController?.refresh()
            },
            onHiddenChanged = {
                reloadHome()
            }
        )
    }

    private fun reloadHome() {
        if (!isAdded) return
        parentFragmentManager.beginTransaction()
            .replace(id, HomeFragment())
            .commitAllowingStateLoss()
    }

    private fun showKeyboard(view: View) {
        view.requestFocus()
        view.post {
            val inputMethodManager =
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            inputMethodManager?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard(view: View) {
        val inputMethodManager =
            requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        inputMethodManager?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    companion object {
        private const val ARG_OPEN_CATEGORY = "arg_open_category"

        fun newInstance(categoryToOpen: String? = null): HomeFragment {
            return HomeFragment().apply {
                arguments = Bundle().apply {
                    if (!categoryToOpen.isNullOrBlank()) {
                        putString(ARG_OPEN_CATEGORY, categoryToOpen)
                    }
                }
            }
        }
    }

}
