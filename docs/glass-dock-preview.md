# Liquid Glass dock preview

Enable **Liquid Glass dock** under HALYN's live preview, then adjust its width,
bottom gap and refraction. Apply HALYN to **Home screen only**. If the launcher
shares the same wallpaper with Lock, set a separate lock wallpaper first. The
dock is off by default, and it does not provide app icons, touches, or overlays.

The preview installs alongside existing HALYN versions. Its editor settings and
wallpaper selections are separate, so import a test wallpaper into the preview.

The AGSL shader samples the actual composed wallpaper. This is independent code
inspired by [Apple's edge lensing and highlights](https://developer.apple.com/videos/play/wwdc2025/219/).
Android 14+ [engine flags](https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine#getWallpaperFlags())
must identify Home only. Shared or unknown visibility stays off.

A56 manual verification: apply to Home only, position behind the native dock, and
inspect refraction over a gridded image. Switch launcher pages, lock, wake,
unlock, and repeat with a shared wallpaper. Test a photo, animated preset and
preview without replacing the lock wallpaper.
