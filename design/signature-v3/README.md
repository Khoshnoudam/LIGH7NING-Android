# LIGH7NING — Signature V3

Original, editable vector geometry. 51 core icons, two color states; 32 status assets; custom brand marks, launcher and notification assets. No third-party icon paths or fonts are bundled.

## Integration for Codex
- Inspect the existing app and replace icon resources selectively, retaining the established Midnight Glass surfaces and all VPN functionality. Default UI icons use 24×24 viewBox, 1.8 stroke, round caps and joins. Gold active state is for navigation/selection, not proof of connection. Use real entitlement and connection state.
- Use SVG source as visual authority. Convert core SVGs to Android VectorDrawable or Compose ImageVector; preserve shapes and aspect ratio. SVG files cannot simply be placed in drawable as SVG. For special surfaces and launcher gradients use supplied PNG where needed. Keep icon tint unspecified when using colored status assets. Use accessible 48dp touch targets.
- `android/res/` contains ready-to-merge notification and adaptive launcher XML plus legacy mipmap PNGs. Merge resources without overwriting unrelated files. Set manifest icon and roundIcon to @mipmap/ic_launcher_signature if approved. Adaptive launcher uses a simplified solid champagne foreground, dark background and monochrome layer for Android 13+. The store icon is separately provided at 512px. The rounded preview icon is not the Play listing icon.
- Use `R.drawable.ic_stat_ligh7ning` for NotificationCompat.Builder.setSmallIcon on actual VPN foreground-service notifications. Keep it white with transparent background; Android controls tint. Do not try to replace the OS-managed VPN key indicator. Use proper existing service lifecycle; never fabricate connected state.
- Notification PNG density variants are optional fallback, not needed if vector works.
- Ping variants use four ascending bars. Level 0 is unknown/no bars; select actual measured latency tier, never random. Display numeric latency independently.
- Palette: Midnight #080F18, Glass #0B1420, Champagne #F6D58C, Ice #79E5F5, Frost #EAF2F8, Success #64DBA3, Error #FF8995. Reconcile with central theme tokens; do not create duplicate theme systems.
- Verify 16/24dp readability, dark/light notification status bars, adaptive icon masks, themed icons, accessibility, and compile on Android. No Android build or physical-device test was performed for this pack.

## Design references (principles, not copied assets)
https://lucide.dev/contribute/icons/design-principles
https://developer.android.com/develop/ui/compose/system/icon_design_adaptive

This pack does not contain flags, font files, or UI background art. Keep existing approved assets for those.
