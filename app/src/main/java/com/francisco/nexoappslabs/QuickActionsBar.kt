package com.francisco.nexoappslabs

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog

object QuickActionsBar {

    private data class QuickAction(
        val iconRes: Int,
        val description: String,
        val primary: () -> Unit,
        val secondary: List<QuickSubAction> = emptyList()
    )

    private data class QuickSubAction(
        val label: String,
        val action: () -> Unit
    )

    fun build(context: Context, compact: Boolean = true): LinearLayout {
        val size = if (compact) 35 else 42
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        root.addView(actionRow(context).apply {
            systemActions(context).forEach { action -> addView(button(context, action, size)) }
        })

        root.addView(actionRow(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = AppUiUtils.dp(context, 6) }

            appActions(context).forEach { action -> addView(button(context, action, size)) }
        })

        return root
    }

    private fun systemActions(context: Context): List<QuickAction> {
        return listOf(
            QuickAction(
                iconRes = R.drawable.ic_wifi,
                description = "Wi‑Fi",
                primary = { QuickSettingsNavigator.openWifi(context) },
                secondary = listOf(
                    QuickSubAction("Abrir Wi‑Fi") { QuickSettingsNavigator.openWifi(context) },
                    QuickSubAction("Internet y red") { QuickSettingsNavigator.openWirelessSettings(context) },
                    QuickSubAction("Uso de datos") { QuickSettingsNavigator.openMobileData(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_bluetooth,
                description = "Bluetooth",
                primary = { QuickSettingsNavigator.openBluetooth(context) },
                secondary = listOf(
                    QuickSubAction("Abrir Bluetooth") { QuickSettingsNavigator.openBluetooth(context) },
                    QuickSubAction("Dispositivos conectados") { QuickSettingsNavigator.openConnectedDevices(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_mobile_data,
                description = "Datos móviles",
                primary = { QuickSettingsNavigator.openMobileData(context) },
                secondary = listOf(
                    QuickSubAction("Uso de datos") { QuickSettingsNavigator.openMobileData(context) },
                    QuickSubAction("Red móvil") { QuickSettingsNavigator.openWirelessSettings(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_camera,
                description = "Cámara",
                primary = { QuickSettingsNavigator.openCamera(context) },
                secondary = listOf(
                    QuickSubAction("Foto") { QuickSettingsNavigator.openCamera(context) },
                    QuickSubAction("Video") { QuickSettingsNavigator.openVideoCamera(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_flashlight,
                description = "Linterna",
                primary = { QuickSettingsNavigator.toggleFlashlight(context) },
                secondary = listOf(
                    QuickSubAction("Encender / apagar") { QuickSettingsNavigator.toggleFlashlight(context) },
                    QuickSubAction("Abrir cámara") { QuickSettingsNavigator.openCamera(context) }
                )
            )
        )
    }

    private fun appActions(context: Context): List<QuickAction> {
        return listOf(
            QuickAction(
                iconRes = R.drawable.ic_whatsapp,
                description = "WhatsApp",
                primary = { QuickSettingsNavigator.openWhatsApp(context) },
                secondary = listOf(
                    QuickSubAction("Abrir WhatsApp") { QuickSettingsNavigator.openWhatsApp(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_spotify,
                description = "Spotify",
                primary = { QuickSettingsNavigator.openSpotify(context) },
                secondary = listOf(
                    QuickSubAction("Abrir Spotify") { QuickSettingsNavigator.openSpotify(context) },
                    QuickSubAction("Buscar en Spotify") { QuickSettingsNavigator.openSpotifySearch(context) },
                    QuickSubAction("Tus canciones") { QuickSettingsNavigator.openSpotifyLikedSongs(context) },
                    QuickSubAction("Configurar playlist próximamente") { QuickSettingsNavigator.showComingSoon(context, "Playlists configurables") }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_youtube,
                description = "YouTube",
                primary = { QuickSettingsNavigator.openYouTube(context) },
                secondary = listOf(
                    QuickSubAction("Abrir YouTube") { QuickSettingsNavigator.openYouTube(context) },
                    QuickSubAction("Buscar en YouTube") { QuickSettingsNavigator.openYouTubeSearch(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_chatgpt,
                description = "ChatGPT",
                primary = { QuickSettingsNavigator.openChatGPT(context) },
                secondary = listOf(
                    QuickSubAction("Abrir ChatGPT") { QuickSettingsNavigator.openChatGPT(context) },
                    QuickSubAction("Abrir Gemini") { QuickSettingsNavigator.openGemini(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_gemini,
                description = "Gemini",
                primary = { QuickSettingsNavigator.openGemini(context) },
                secondary = listOf(
                    QuickSubAction("Abrir Gemini") { QuickSettingsNavigator.openGemini(context) },
                    QuickSubAction("Abrir ChatGPT") { QuickSettingsNavigator.openChatGPT(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_netflix,
                description = "Netflix",
                primary = { QuickSettingsNavigator.openNetflix(context) },
                secondary = listOf(
                    QuickSubAction("Abrir Netflix") { QuickSettingsNavigator.openNetflix(context) },
                    QuickSubAction("Abrir Disney+") { QuickSettingsNavigator.openDisney(context) }
                )
            ),
            QuickAction(
                iconRes = R.drawable.ic_disney,
                description = "Disney+",
                primary = { QuickSettingsNavigator.openDisney(context) },
                secondary = listOf(
                    QuickSubAction("Abrir Disney+") { QuickSettingsNavigator.openDisney(context) },
                    QuickSubAction("Abrir Netflix") { QuickSettingsNavigator.openNetflix(context) }
                )
            )
        )
    }

    private fun actionRow(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
    }

    private fun button(context: Context, action: QuickAction, sizeDp: Int): FrameLayout {
        return FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            contentDescription = action.description
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = AppUiUtils.dp(context, sizeDp / 2).toFloat()
                setOrientation(GradientDrawable.Orientation.TL_BR)
                setColors(intArrayOf(
                    Color.argb(226, 22, 33, 50),
                    Color.argb(206, 13, 24, 38)
                ))
                setStroke(AppUiUtils.dp(context, 1), Color.argb(110, 68, 88, 112))
            }
            setOnClickListener { AnimationUtils.press(this) { action.primary() } }
            setOnLongClickListener {
                if (action.secondary.isEmpty()) return@setOnLongClickListener false
                AnimationUtils.press(this) { showActionMenu(context, action) }
                true
            }
            layoutParams = LinearLayout.LayoutParams(
                AppUiUtils.dp(context, sizeDp),
                AppUiUtils.dp(context, sizeDp)
            ).apply { leftMargin = AppUiUtils.dp(context, 6) }

            addView(ImageView(context).apply {
                setImageResource(action.iconRes)
                setColorFilter(UiConstants.ACCENT)
                layoutParams = FrameLayout.LayoutParams(
                    AppUiUtils.dp(context, 19),
                    AppUiUtils.dp(context, 19),
                    Gravity.CENTER
                )
            })
        }
    }

    private fun showActionMenu(context: Context, action: QuickAction) {
        val labels = action.secondary.map { it.label }.toTypedArray()
        AlertDialog.Builder(context)
            .setTitle(action.description)
            .setItems(labels) { dialog, which ->
                dialog.dismiss()
                action.secondary.getOrNull(which)?.action?.invoke()
            }
            .show()
    }
}
