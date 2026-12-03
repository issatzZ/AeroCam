package com.isscdev.aerocam.settings

/** [rebind] true berarti kamera harus disiapkan ulang setelah nilai berubah. */
sealed class SettingRow {
    class Choice(
        val title: String,
        val options: List<String>,
        val selected: Int,
        val rebind: Boolean,
        val apply: (Int) -> Unit
    ) : SettingRow()

    class Toggle(
        val title: String,
        val on: Boolean,
        val rebind: Boolean,
        val flip: () -> Unit
    ) : SettingRow()

    /** Teks bebas yang diisi lewat kotak dialog. [value] kosong berarti memakai [automatic]. */
    class Text(
        val title: String,
        val value: String,
        val automatic: String,
        val maxLength: Int,
        val save: (String) -> Unit
    ) : SettingRow()

    class Info(val title: String, val value: String) : SettingRow()

    class Action(val title: String, val run: () -> Unit) : SettingRow()
}

class SettingCategory(
    val id: String,
    val title: String,
    val summary: String,
    val icon: Int,
    val rows: List<SettingRow>
)
