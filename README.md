# Reel AutoScroll

Instagram Reels / YouTube Shorts me video khatam hone par agli video pe scroll + ads skip.

## APK banana (GitHub)
1. Naya repo banao, is folder ki saari files (`.github` folder ke saath) push/upload karo.
2. Repo ke **Actions** tab me "Build APK" chalega (3-5 min).
3. Run kholo -> neeche **Artifacts** me `ReelAutoScroll-debug` download karo -> zip me `app-debug.apk`.

## Use
1. APK install karo (Android 11+).
2. Settings -> Accessibility -> Reel AutoScroll -> ON.
   (Android 13+ pe grey ho to: App info -> ⋮ -> "Allow restricted settings".)
3. App kholo -> "Auto-scroll ON" -> Instagram/YouTube kholo.
4. Check karne ke liye "Debug toast" ON karo.

## Tuning
Video-end detection screenshot ke neeche wali progress bar (laal/safed) se hota hai.
Agar nahi pakadta to `findProgress()` (AutoScrollService.kt) me rang/jagah adjust karo,
ya app me fallback timer slider use karo.
