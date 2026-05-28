package com.francisco.nexoappslabs

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.util.Collections

object CategoryEditBottomSheet {

    fun show(
        context: Context,
        rawCategories: List<AppCategory>,
        onSaved: () -> Unit
    ) {
        val items = CategoryCustomizationManager.buildEditableItems(context, rawCategories)
        val dialog = BottomSheetDialog(context)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                AppUiUtils.dp(context, 18),
                AppUiUtils.dp(context, 18),
                AppUiUtils.dp(context, 18),
                AppUiUtils.dp(context, 14)
            )
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = UiConstants.SURFACE,
                radiusDp = 28,
                strokeColor = UiConstants.BORDER,
                strokeWidthDp = 1
            )
        }

        root.addView(TextView(context).apply {
            text = "Editar categorías"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiConstants.TEXT_PRIMARY)
            includeFontPadding = false
        })

        root.addView(TextView(context).apply {
            text = "Arrastra para ordenar. Toca una categoría para renombrarla."
            textSize = 13f
            setTextColor(UiConstants.TEXT_SECONDARY)
            includeFontPadding = false
            setPadding(0, AppUiUtils.dp(context, 8), 0, AppUiUtils.dp(context, 14))
        })

        val recyclerView = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            overScrollMode = RecyclerView.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                AppUiUtils.dp(context, 390)
            )
        }

        val adapter = CategoryEditAdapter(context, items)
        recyclerView.adapter = adapter

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                source: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                adapter.move(source.bindingAdapterPosition, target.bindingAdapterPosition)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun isLongPressDragEnabled(): Boolean = true
        })
        touchHelper.attachToRecyclerView(recyclerView)
        root.addView(recyclerView)

        root.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, AppUiUtils.dp(context, 14), 0, 0)

            addView(actionText(context, "Restablecer", UiConstants.TEXT_SECONDARY) {
                CategoryCustomizationManager.reset(context)
                dialog.dismiss()
                onSaved()
            }, LinearLayout.LayoutParams(0, AppUiUtils.dp(context, 48), 1f))

            addView(actionText(context, "Cancelar", UiConstants.TEXT_SECONDARY) {
                dialog.dismiss()
            }, LinearLayout.LayoutParams(0, AppUiUtils.dp(context, 48), 1f).apply {
                marginStart = AppUiUtils.dp(context, 8)
            })

            addView(actionText(context, "Guardar", UiConstants.TEXT_PRIMARY, filled = true) {
                CategoryCustomizationManager.save(context, adapter.currentItems())
                dialog.dismiss()
                onSaved()
            }, LinearLayout.LayoutParams(0, AppUiUtils.dp(context, 48), 1f).apply {
                marginStart = AppUiUtils.dp(context, 8)
            })
        })

        dialog.setContentView(root)
        dialog.show()
    }

    private fun actionText(
        context: Context,
        label: String,
        color: Int,
        filled: Boolean = false,
        action: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(color)
            includeFontPadding = false
            background = AppUiUtils.roundedDrawable(
                context = context,
                color = if (filled) UiConstants.ACCENT_SOFT else UiConstants.SURFACE_ALT,
                radiusDp = 18,
                strokeColor = if (filled) UiConstants.ACCENT else UiConstants.BORDER,
                strokeWidthDp = 1
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { AnimationUtils.press(this) { action() } }
        }
    }

    private class CategoryEditAdapter(
        private val context: Context,
        private val items: MutableList<CategoryCustomizationManager.EditableCategory>
    ) : RecyclerView.Adapter<CategoryEditAdapter.Holder>() {

        fun currentItems(): List<CategoryCustomizationManager.EditableCategory> = items.toList()

        fun move(from: Int, to: Int) {
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return
            if (from < 0 || to < 0 || from >= items.size || to >= items.size) return
            Collections.swap(items, from, to)
            notifyItemMoved(from, to)
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): Holder {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    AppUiUtils.dp(context, 12),
                    AppUiUtils.dp(context, 10),
                    AppUiUtils.dp(context, 12),
                    AppUiUtils.dp(context, 10)
                )
                background = AppUiUtils.roundedDrawable(
                    context = context,
                    color = UiConstants.SURFACE_ALT,
                    radiusDp = 20,
                    strokeColor = UiConstants.BORDER,
                    strokeWidthDp = 1
                )
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    AppUiUtils.dp(context, 70)
                ).apply {
                    bottomMargin = AppUiUtils.dp(context, 8)
                }
            }

            val drag = TextView(context).apply {
                text = "☰"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(UiConstants.TEXT_MUTED)
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(AppUiUtils.dp(context, 38), LinearLayout.LayoutParams.MATCH_PARENT)
            }
            row.addView(drag)

            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            val name = TextView(context).apply {
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiConstants.TEXT_PRIMARY)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
            }
            val detail = TextView(context).apply {
                textSize = 12f
                setTextColor(UiConstants.TEXT_SECONDARY)
                includeFontPadding = false
                setPadding(0, AppUiUtils.dp(context, 5), 0, 0)
            }
            texts.addView(name)
            texts.addView(detail)
            row.addView(texts)

            val edit = TextView(context).apply {
                text = "Editar"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(UiConstants.ACCENT)
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(AppUiUtils.dp(context, 70), AppUiUtils.dp(context, 40))
            }
            row.addView(edit)

            return Holder(row, name, detail, edit)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.name.text = item.displayName
            holder.detail.text = "${item.appCount} apps · original: ${item.originalName}"
            holder.itemView.setOnClickListener { rename(holder.bindingAdapterPosition) }
            holder.edit.setOnClickListener { rename(holder.bindingAdapterPosition) }
        }

        override fun getItemCount(): Int = items.size

        private fun rename(position: Int) {
            if (position == RecyclerView.NO_POSITION || position !in items.indices) return
            val item = items[position]
            val input = EditText(context).apply {
                setText(item.displayName)
                setSelection(text.length)
                textSize = 16f
                setSingleLine(true)
                setTextColor(UiConstants.TEXT_PRIMARY)
                setHintTextColor(UiConstants.TEXT_MUTED)
                background = AppUiUtils.roundedDrawable(
                    context = context,
                    color = UiConstants.SURFACE_ALT,
                    radiusDp = 14,
                    strokeColor = UiConstants.BORDER,
                    strokeWidthDp = 1
                )
                setPadding(
                    AppUiUtils.dp(context, 12),
                    AppUiUtils.dp(context, 8),
                    AppUiUtils.dp(context, 12),
                    AppUiUtils.dp(context, 8)
                )
            }

            val container = FrameLayout(context).apply {
                setPadding(
                    AppUiUtils.dp(context, 4),
                    AppUiUtils.dp(context, 8),
                    AppUiUtils.dp(context, 4),
                    0
                )
                addView(input)
            }

            val dialog = AlertDialog.Builder(context)
                .setTitle("Renombrar categoría")
                .setView(container)
                .setNegativeButton("Cancelar", null)
                .setNeutralButton("Restaurar") { _, _ ->
                    item.displayName = item.originalName
                    notifyItemChanged(position)
                }
                .setPositiveButton("Guardar") { _, _ ->
                    val value = input.text?.toString()?.trim().orEmpty()
                    item.displayName = value.ifBlank { item.originalName }
                    notifyItemChanged(position)
                }
                .show()

            input.post {
                input.requestFocus()
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                    ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        class Holder(
            itemView: View,
            val name: TextView,
            val detail: TextView,
            val edit: TextView
        ) : RecyclerView.ViewHolder(itemView)
    }
}
