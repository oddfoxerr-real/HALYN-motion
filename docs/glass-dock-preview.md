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

## 0.36.1 studio follow-up

The new preview fits the phone's aspect ratio, does not cover the lower edge
with text, and keeps the dock at the physical screen's bottom rather than the
wallpaper buffer or imported image's lower edge. In the editor use
**Wallpaper**, **Dock**, **Widgets**, and **Clock** for separate workflows.
Find **Fit**, **Fill**, and **Auto** after choosing a photo. Subject layers and
the online gallery only expand when requested. Built-in live scenes do not
require an imported photo.

Test a tall photo and a landscape photo with Fit and Fill on Galaxy A56.
Check the dock in the unobstructed preview first; then apply to Home only and
verify on the leftmost/rightmost launcher pages and after lock/unlock. One UI
versions that report an ambiguous/shared wallpaper will still hide the dock.
Set a separate Lock screen wallpaper, then reapply HALYN to Home only.

The preview app is separate from previous APKs to avoid replacing a differently
signed debug build. Reopen your chosen photo in **HALYN Studio Preview**.

Choose **Choose photo** for Android’s photo picker, or **Browse device files**
for downloads and other files. An automatic subject cutout now changes only
the photo layers. **Clock → Off** hides clocks without removing other widgets;
adding a Clock widget explicitly turns it back on.
