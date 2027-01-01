package org.opensense.core.model

/** The user's XUV500 variant; helps explain which sensors a variant may or may not have. */
data class VehicleProfile(val variant: String) {
    init { require(variant in VARIANTS) }
    val label: String get() = "XUV500 $variant"
    /** Whether Mahindra fitted tyre sensors (Tyre-Tronics); null where no source says so for certain. */
    val tyreSensors: Boolean? get() = when (variant) {
        "W5", "W7" -> false
        "W8", "W8 AWD", "W9", "W10", "W10 AWD", "W11", "W11 (O)", "G AT" -> true
        else -> null
    }
    companion object {
        val VARIANTS = listOf("W3", "W4", "W5", "W6", "W7", "W8", "W8 AWD", "W9", "W10", "W10 AWD", "W11", "W11 (O)", "G AT", "Other / unsure")
    }
}
