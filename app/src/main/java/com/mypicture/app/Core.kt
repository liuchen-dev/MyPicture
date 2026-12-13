package com.mypicture.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Bahasa aplikasi. Ubah Lang.en -> seluruh teks langsung ikut berganti. */
object Lang { var en by mutableStateOf(false) }

fun tr(id: String, en: String): String = if (Lang.en) en else id

class Pal(val dark: Boolean, val bg: Color, val surface: Color, val accent: Color, val text: Color)

class ThemeDef(val nameId: String, val nameEn: String, val pal: Pal, val swatch: Color = pal.accent)

// 4 tema pertama urutannya SAMA dengan versi lama (supaya pilihan tema lama tidak berubah).
val THEMES = listOf(
    ThemeDef("Gelap", "Dark",
        Pal(true, Color(0xFF0E0E10), Color(0xFF1A1A1E), Color(0xFF8AB4F8), Color(0xFFE8E8EA)), Color(0xFF17171B)),
    ThemeDef("Biru Neon", "Neon Blue",
        Pal(true, Color(0xFF0A1020), Color(0xFF121B33), Color(0xFF38BDF8), Color(0xFFDCE8F5)), Color(0xFF38BDF8)),
    ThemeDef("Langit Lembut", "Soft Sky",
        Pal(false, Color(0xFFEAF4FD), Color(0xFFD6E9F8), Color(0xFF4A9BD9), Color(0xFF1B2B3A)), Color(0xFFA9D5F5)),
    ThemeDef("Putih", "White",
        Pal(false, Color.White, Color(0xFFF2F2F2), Color(0xFF1A73E8), Color(0xFF202124)), Color.White),
    ThemeDef("Teal Malam", "Midnight Teal",
        Pal(true, Color(0xFF07161A), Color(0xFF0F262C), Color(0xFF2DD4BF), Color(0xFFDDF3F0)), Color(0xFF0F766E)),
    ThemeDef("Ungu Senja", "Dusk Violet",
        Pal(true, Color(0xFF0F0B24), Color(0xFF1A1538), Color(0xFFA78BFA), Color(0xFFEAE6FF)), Color(0xFF8B6FE0)),
)

enum class Fx(val id: String, val en: String, val icon: String) {
    NONE("Tanpa efek", "None", "∅"),
    RAIN("Hujan rintik", "Light rain", "🌧"),
    SNOW("Salju & musim dingin", "Snow & winter", "❄"),
    FIREFLY("Kunang-kunang", "Fireflies", "✨"),
    STARS("Bintang berkelip", "Twinkling stars", "⭐"),
    LEAVES("Daun gugur (musim gugur)", "Autumn leaves", "🍁"),
    METEOR("Bintang jatuh", "Shooting stars", "🌠"),
}
