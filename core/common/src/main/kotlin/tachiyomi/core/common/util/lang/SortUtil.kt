package tachiyomi.core.common.util.lang

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

// KMK -->
private val collator = ThreadLocal.withInitial {
    val locale = Locale.getDefault()
    Collator.getInstance(locale).apply {
        strength = Collator.PRIMARY
    }
}
// KMK <--

fun String.compareToWithCollator(other: String): Int {
    return /* KMK --> */ collator.get()!! /* KMK <-- */.compare(this, other)
}

// KMK -->
fun String.toCollationKey(): CollationKey {
    return collator.get()!!.getCollationKey(this)
}
// KMK <--
