package com.francisco.nexoappslabs

object CategoryIconResolver {

    data class IconSpec(val iconRes: Int, val tint: Int)

    fun resolve(categoryName: String): IconSpec {
        val n = AppSearchEngine.normalize(categoryName)
        return when {
            n.contains("juego") || n.contains("game") || n.contains("gaming") ->
                IconSpec(R.drawable.ic_cat_games, color("#B9A8F2"))

            n.contains("hogar") || n.contains("casa") || n.contains("smart home") || n.contains("alexa") || n.contains("home") ->
                IconSpec(R.drawable.ic_cat_smart_home, color("#9FC7E8"))

            n.contains("billetera") || n.contains("wallet") || n.contains("pago") || n.contains("yape") || n.contains("plin") ->
                IconSpec(R.drawable.ic_cat_wallet, color("#E0C894"))

            n.contains("banco") || n.contains("finanza") || n.contains("caja") ->
                IconSpec(R.drawable.ic_cat_bank, color("#AFC7EA"))

            n.contains("red") || n.contains("social") || n.contains("instagram") || n.contains("tiktok") ->
                IconSpec(R.drawable.ic_cat_social, color("#D8A7A7"))

            n.contains("mensaje") || n.contains("chat") || n.contains("whatsapp") || n.contains("telegram") ->
                IconSpec(R.drawable.ic_cat_message, color("#C7B9F0"))

            n == "ia" || n.contains("inteligencia") || n.contains("ai") || n.contains("gpt") || n.contains("gemini") ->
                IconSpec(R.drawable.ic_cat_ai, color("#C9D7EA"))

            n.contains("delivery") || n.contains("reparto") || n.contains("comida") ->
                IconSpec(R.drawable.ic_cat_delivery, color("#9FB7E6"))

            n.contains("transporte") || n.contains("taxi") || n.contains("viaje urbano") ->
                IconSpec(R.drawable.ic_cat_transport, color("#D9D49E"))

            n.contains("streaming") || n.contains("video") || n.contains("youtube") || n.contains("netflix") ->
                IconSpec(R.drawable.ic_cat_streaming, color("#D6A0B8"))

            n.contains("musica") || n.contains("audio") || n.contains("podcast") ->
                IconSpec(R.drawable.ic_cat_music, color("#8FD2E5"))

            n.contains("google") ->
                IconSpec(R.drawable.ic_cat_google, color("#C6B4F0"))

            n.contains("compra") || n.contains("shopping") || n.contains("tienda") ->
                IconSpec(R.drawable.ic_cat_shopping, color("#DDA9D8"))

            n.contains("super") || n.contains("mercado") || n.contains("market") ->
                IconSpec(R.drawable.ic_cat_market, color("#9CB8E8"))

            n.contains("productividad") || n.contains("tarea") || n.contains("notas") || n.contains("office") ->
                IconSpec(R.drawable.ic_cat_productivity, color("#BFD0E4"))

            n.contains("trabajo") || n.contains("reunion") || n.contains("reuniones") || n.contains("correo") ->
                IconSpec(R.drawable.ic_cat_work, color("#B7C6D9"))

            n.contains("archivo") || n.contains("nube") || n.contains("cloud") || n.contains("file") ->
                IconSpec(R.drawable.ic_cat_files, color("#A9C2DD"))

            n.contains("herramienta") || n.contains("utilidad") || n.contains("config") || n.contains("reloj") ->
                IconSpec(R.drawable.ic_cat_tools, color("#C0C7D2"))

            n.contains("seguridad") || n.contains("auth") || n.contains("vpn") || n.contains("password") ->
                IconSpec(R.drawable.ic_cat_security, color("#E0A9B1"))

            n.contains("educacion") || n.contains("aprender") || n.contains("classroom") ->
                IconSpec(R.drawable.ic_cat_education, color("#CBB889"))

            n.contains("foto") || n.contains("edicion") || n.contains("camara") || n.contains("galeria") ->
                IconSpec(R.drawable.ic_cat_photo, color("#C8A4D8"))

            n.contains("salud") || n.contains("fitness") || n.contains("health") ->
                IconSpec(R.drawable.ic_cat_health, color("#A8D1B3"))

            n.contains("viajes") || n.contains("hotel") || n.contains("vuelo") || n.contains("travel") ->
                IconSpec(R.drawable.ic_cat_travel, color("#A7CBE8"))

            n.contains("noticia") || n.contains("lectura") || n.contains("libro") ->
                IconSpec(R.drawable.ic_cat_reading, color("#DAC79F"))

            else ->
                IconSpec(R.drawable.ic_cat_default, color("#8FB9E8"))
        }
    }

    private fun color(hex: String): Int = android.graphics.Color.parseColor(hex)
}
