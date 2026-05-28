package com.francisco.nexoappslabs

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog

object CategoryCreateBottomSheet {
    fun show(
        context: Context,
        allApps: List<InstalledApp>,
        onCreated: () -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val selected = linkedSetOf<String>()
        var currentQuery = ""

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AppUiUtils.dp(context, 18), AppUiUtils.dp(context, 18), AppUiUtils.dp(context, 18), AppUiUtils.dp(context, 14))
            background = AppUiUtils.roundedDrawable(context, UiConstants.SURFACE, 28, UiConstants.BORDER, 1)
        }

        root.addView(TextView(context).apply {
            text = "Crear categoría"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiConstants.TEXT_PRIMARY)
            includeFontPadding = false
        })

        val nameInput = EditText(context).apply {
            hint = "Nombre de categoría"
            textSize = 15f
            setSingleLine(true)
            setTextColor(UiConstants.TEXT_PRIMARY)
            setHintTextColor(UiConstants.TEXT_MUTED)
            background = AppUiUtils.roundedDrawable(context, UiConstants.SURFACE_ALT, 18, UiConstants.BORDER, 1)
            setPadding(AppUiUtils.dp(context, 14), 0, AppUiUtils.dp(context, 14), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AppUiUtils.dp(context, 50)).apply {
                topMargin = AppUiUtils.dp(context, 14)
                bottomMargin = AppUiUtils.dp(context, 10)
            }
        }
        root.addView(nameInput)

        var adapter: AppPickerAdapter? = null

        val searchInput = AppUiUtils.searchBoxDebounced(context, "Buscar apps para agregar...", 120L) { query ->
            currentQuery = query
            adapter?.submit(AppSearchEngine.search(allApps, currentQuery))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AppUiUtils.dp(context, 48)).apply {
                bottomMargin = AppUiUtils.dp(context, 10)
            }
        }
        root.addView(searchInput)

        val counter = TextView(context).apply {
            text = "0 seleccionadas"
            textSize = 12f
            setTextColor(UiConstants.TEXT_SECONDARY)
            includeFontPadding = false
            setPadding(0, 0, 0, AppUiUtils.dp(context, 10))
        }
        root.addView(counter)

        val recycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            overScrollMode = RecyclerView.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AppUiUtils.dp(context, 360))
        }
        adapter = AppPickerAdapter(context, selected) {
            counter.text = if (selected.size == 1) "1 seleccionada" else "${selected.size} seleccionadas"
        }
        recycler.adapter = adapter
        root.addView(recycler)
        adapter?.submit(allApps.sortedBy { it.name.lowercase() })

        root.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, AppUiUtils.dp(context, 14), 0, 0)
            addView(actionButton(context, "Cancelar", false) { dialog.dismiss() }, LinearLayout.LayoutParams(0, AppUiUtils.dp(context, 48), 1f))
            addView(actionButton(context, "Crear", true) {
                val name = nameInput.text?.toString()?.trim().orEmpty()
                if (name.isBlank()) {
                    Toast.makeText(context, "Ingresa un nombre para la categoría", Toast.LENGTH_SHORT).show()
                    return@actionButton
                }
                val created = CategoryProManager.createCustomCategory(context, name, selected.toList())
                if (!created) {
                    Toast.makeText(context, "No se pudo crear. Revisa si el nombre ya existe.", Toast.LENGTH_SHORT).show()
                    return@actionButton
                }
                dialog.dismiss()
                onCreated()
            }, LinearLayout.LayoutParams(0, AppUiUtils.dp(context, 48), 1f).apply {
                marginStart = AppUiUtils.dp(context, 10)
            })
        })

        dialog.setContentView(root)
        dialog.show()
        nameInput.post {
            nameInput.requestFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.showSoftInput(nameInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun actionButton(context: Context, label: String, primary: Boolean, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(if (primary) UiConstants.TEXT_PRIMARY else UiConstants.TEXT_SECONDARY)
            background = AppUiUtils.roundedDrawable(
                context,
                if (primary) UiConstants.ACCENT_SOFT else UiConstants.SURFACE_ALT,
                18,
                if (primary) UiConstants.ACCENT else UiConstants.BORDER,
                1
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { AnimationUtils.press(this) { onClick() } }
        }
    }

    private class AppPickerAdapter(
        private val context: Context,
        private val selectedPackages: MutableSet<String>,
        private val onSelectionChanged: () -> Unit
    ) : RecyclerView.Adapter<AppPickerAdapter.Holder>() {

        private val apps = mutableListOf<InstalledApp>()

        fun submit(newApps: List<InstalledApp>) {
            apps.clear()
            apps.addAll(newApps)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(AppUiUtils.dp(context, 10), AppUiUtils.dp(context, 8), AppUiUtils.dp(context, 10), AppUiUtils.dp(context, 8))
                background = AppUiUtils.roundedDrawable(context, UiConstants.SURFACE_ALT, 16, UiConstants.BORDER, 1)
                layoutParams = RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, AppUiUtils.dp(context, 58)).apply {
                    bottomMargin = AppUiUtils.dp(context, 7)
                }
                isClickable = true
                isFocusable = true
            }
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(AppUiUtils.dp(context, 34), AppUiUtils.dp(context, 34)).apply {
                    rightMargin = AppUiUtils.dp(context, 10)
                }
            }
            row.addView(icon)
            val name = TextView(context).apply {
                textSize = 14f
                setTextColor(UiConstants.TEXT_PRIMARY)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(name)
            val check = TextView(context).apply {
                textSize = 18f
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(AppUiUtils.dp(context, 34), AppUiUtils.dp(context, 34))
            }
            row.addView(check)
            return Holder(row, icon, name, check)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = apps[position]
            val selected = app.packageName in selectedPackages
            holder.icon.setImageDrawable(IconCacheManager.getIcon(context, app))
            holder.name.text = app.name
            holder.check.text = if (selected) "✓" else "+"
            holder.check.setTextColor(if (selected) UiConstants.ACCENT else UiConstants.TEXT_MUTED)
            holder.itemView.setOnClickListener {
                if (app.packageName in selectedPackages) selectedPackages.remove(app.packageName) else selectedPackages.add(app.packageName)
                notifyItemChanged(position)
                onSelectionChanged()
            }
        }

        override fun getItemCount(): Int = apps.size

        class Holder(itemView: View, val icon: ImageView, val name: TextView, val check: TextView) : RecyclerView.ViewHolder(itemView)
    }
}
