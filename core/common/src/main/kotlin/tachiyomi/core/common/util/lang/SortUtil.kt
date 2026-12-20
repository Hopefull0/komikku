package tachiyomi.core.common.util.lang

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

private val collator by lazy {
    val locale = Locale.getDefault()
    Collator.getInstance(locale).apply {
        strength = Collator.PRIMARY
    }
}

fun String.compareToWithCollator(other: String): Int {
    return collator.compare(this, other)
}

// KMK -->
fun String.toCollationKey(): CollationKey {
    return collator.getCollationKey(this)
}
// KMK <--
