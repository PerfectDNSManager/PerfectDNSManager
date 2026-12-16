# Android TV banner

The high-resolution original stays here for future artwork updates. Android TV
uses the existing 320 × 180 px banner in `app/src/main/res/mipmap-xhdpi`,
following the [Android TV launcher guidance](https://developer.android.com/design/ui/tv/guides/system/tv-app-icon-guidelines).
Provider logos and QR codes are displayed in fixed-size views. Their source
bitmaps are kept in `drawable-nodpi` to avoid pre-scaling them at decode time.

The original opaque monochrome graphic is archived here. The Android themed
icon uses a transparent vector mask so the launcher can supply its own colors.
The full-color launcher icon has not changed.
