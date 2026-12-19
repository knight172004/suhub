package com.suhub.app

/**
 * One design scale for the whole app: spacings, corner radii, icon sizes and the fixed
 * heights of rows, buttons and the bottom bar. Screens read from here instead of
 * inventing their own numbers.
 */
object Tokens {
    const val Space4 = 4
    const val Space8 = 8
    const val Space12 = 12
    const val Space16 = 16
    const val Space20 = 20
    const val Space24 = 24

    const val Radius12 = 12
    const val Radius16 = 16
    const val Radius20 = 20
    const val Radius28 = 28

    const val Icon20 = 20
    const val Icon24 = 24

    const val Chart = 36

    const val Row = 56
    const val Button = 52
    const val ButtonCompact = 36
    const val ButtonDialog = 40
    const val NavBar = 64

    val spacing: List<Int> = listOf(Space4, Space8, Space12, Space16, Space20, Space24)
    val radii: List<Int> = listOf(Radius12, Radius16, Radius20, Radius28)
    val icons: List<Int> = listOf(Icon20, Icon24)
}
