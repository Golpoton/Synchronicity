package com.golpoton.synchronicity.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// Color format: Color(0xAARRGGBB)
//   AA = Alpha (FF = 100% opaque, 80 = ~50% transparent)
//   RR = Red, GG = Green, BB = Blue
//
// Tip: Click the color swatch in the Android Studio gutter to pick new colors.
// ============================================================================

// ----------------------------------------------------------------------------
// LIGHT THEME PALETTE
// Neutral light-gray background with pure white inner cards and black text.
// ----------------------------------------------------------------------------

/** Primary action buttons (e.g., "Sync Now", "Done", "Save"), active switches, and primary icons. */
val PrimaryLight = Color(0xFF1E293B)

/** Text and icons rendered on top of PrimaryLight surfaces (e.g., button labels). */
val OnPrimaryLight = Color(0xFFFFFFFF)

/** Background of the top Status & Last Sync hero card on HomeScreen. */
val PrimaryContainerLight = Color(0xFFE3E7EE)

/** Text and icons inside PrimaryContainerLight (hero card text). */
val OnPrimaryContainerLight = Color(0xFF000000)

/** Secondary accent color (used for subtle highlights and secondary emphasis). */
val SecondaryLight = Color(0xFF0F766E)

/** Text and icons rendered on top of SecondaryLight surfaces. */
val OnSecondaryLight = Color(0xFFFFFFFF)

/** Background of badges/pills such as the Wi-Fi network badge and success test banners. */
val SecondaryContainerLight = Color(0xFFE6EAEF)

/** Text and icons inside SecondaryContainerLight. */
val OnSecondaryContainerLight = Color(0xFF000000)

/** Tertiary accent color for supporting UI elements. */
val TertiaryLight = Color(0xFF475569)

/** Text and icons rendered on top of TertiaryLight surfaces. */
val OnTertiaryLight = Color(0xFFFFFFFF)

/** Supporting container background for tertiary elements. */
val TertiaryContainerLight = Color(0xFFECEFF4)

/** Text and icons inside TertiaryContainerLight. */
val OnTertiaryContainerLight = Color(0xFF000000)

/** Main screen background behind cards and lists in light mode. */
val BackgroundLight = Color(0xFFCCDEDE)

/** Top app bar, bottom navigation bar, and default Surface background in light mode. */
val SurfaceLight = Color(0xFFF3F5F8)

/** Subtle neutral surface variant for dividers and inactive chips. */
val SurfaceVariantLight = Color(0xFFE5E8EE)

/** Primary body text and titles across all screens in light mode. */
val OnSurfaceLight = Color(0xFF000000)

/** Secondary / muted subtitles, descriptions, and captions in light mode. */
val OnSurfaceVariantLight = Color(0xFF4B5563)

/** Strong borders (e.g., text fields and stepper pill outlines). */
val OutlineLight = Color(0xFFCBD5E1)

/** Subtle card borders (e.g., grouped section cards and inner setting cards). */
val OutlineVariantLight = Color(0xFFDCE1E9)

/** Inner nested setting cards (pure white cards inside grouped sections) and Home folder cards. */
val SurfaceContainerLowestLight = Color(0xFFFFFFFF)

/** Elevated card background and stepper pill center background. */
val SurfaceContainerLowLight = Color(0xFFFFFFFF)

/** Outer grouped section card container in Settings detail screens. */
val SurfaceContainerLight = Color(0xFFE6E9EF)

/** Circular +/- buttons inside stepper pills and emphasized controls. */
val SurfaceContainerHighLight = Color(0xFFDCE0E7)

/** Highest elevation container tone for pressed/selected states. */
val SurfaceContainerHighestLight = Color(0xFFD1D6DF)

// ----------------------------------------------------------------------------
// DARK THEME PALETTE
// Deep navy-slate background with layered dark blue-gray cards and teal/sage accents.
// ----------------------------------------------------------------------------

/** Primary action buttons ("Sync Now", "Done") and active switches in dark mode. */
val PrimaryDark = Color(0xFF84B395)

/** Text and icons rendered on top of PrimaryDark buttons (dark text on sage green). */
val OnPrimaryDark = Color(0xFF091610)

/** Background of the top Status & Last Sync hero card on HomeScreen in dark mode. */
val PrimaryContainerDark = Color(0xFF162436)

/** Text and icons inside PrimaryContainerDark. */
val OnPrimaryContainerDark = Color(0xFFF1F5F9)

/** Highlight border color for emphasized grouped sections and secondary accents in dark mode. */
val SecondaryDark = Color(0xFF25D0C7)

/** Text and icons rendered on top of SecondaryDark surfaces. */
val OnSecondaryDark = Color(0xFF04201E)

/** Background of Wi-Fi network badge and success test banners in dark mode. */
val SecondaryContainerDark = Color(0xFF1D2C40)

/** Text and icons inside SecondaryContainerDark. */
val OnSecondaryContainerDark = Color(0xFFE6EDF6)

/** Tertiary accent color in dark mode. */
val TertiaryDark = Color(0xFF93C5FD)

/** Text and icons rendered on top of TertiaryDark surfaces. */
val OnTertiaryDark = Color(0xFF0B1F3A)

/** Supporting container background for tertiary elements in dark mode. */
val TertiaryContainerDark = Color(0xFF1B2E47)

/** Text and icons inside TertiaryContainerDark. */
val OnTertiaryContainerDark = Color(0xFFE2EEFF)

/** Main screen background in dark mode (deep navy-black). */
val BackgroundDark = Color(0xFF0A111B)

/** Top app bar, bottom navigation bar, and default Surface background in dark mode. */
val SurfaceDark = Color(0xFF0A111B)

/** Subtle surface variant for dividers and inactive chips in dark mode. */
val SurfaceVariantDark = Color(0xFF1F2F45)

/** Primary body text and titles across all screens in dark mode. */
val OnSurfaceDark = Color(0xFFF1F5F9)

/** Secondary / muted subtitles, descriptions, and captions in dark mode. */
val OnSurfaceVariantDark = Color(0xFF94A3B8)

/** Strong borders (text fields, stepper pill outlines) in dark mode. */
val OutlineDark = Color(0xFF2C3E55)

/** Subtle card borders for outer/inner containers in dark mode. */
val OutlineVariantDark = Color(0xFF223247)

/** Inner nested setting cards in dark mode (darker than outer grouped section card). */
val SurfaceContainerLowestDark = Color(0xFF0F1926)

/** Elevated card background and stepper pill center background in dark mode. */
val SurfaceContainerLowDark = Color(0xFF131F2F)

/** Outer grouped section card container in Settings detail screens in dark mode. */
val SurfaceContainerDark = Color(0xFF182639)

/** Circular +/- buttons inside stepper pills in dark mode. */
val SurfaceContainerHighDark = Color(0xFF213248)

/** Highest elevation container tone in dark mode. */
val SurfaceContainerHighestDark = Color(0xFF2A3E57)

// ----------------------------------------------------------------------------
// SEMANTIC STATUS COLORS
// Used for folder health checkmarks, permission checks, and warning banners.
// ----------------------------------------------------------------------------

/** "Everything OK" / green checkmark color in light mode. */
val SuccessGreenLight = Color(0xFF1B7A43)

/** "Everything OK" / green checkmark color in dark mode. */
val SuccessGreenDark = Color(0xFF6DD58C)

/** Warning / attention-needed amber color in light mode. */
val WarningAmberLight = Color(0xFFB25E09)

/** Warning / attention-needed amber color in dark mode. */
val WarningAmberDark = Color(0xFFFFB96C)
