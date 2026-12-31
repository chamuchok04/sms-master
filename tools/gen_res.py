import os, sys
root = sys.argv[1]
icons = {
 "lock":"M5 11h14v10H5z M8 11V7a4 4 0 0 1 8 0v4",
 "bank":"M3 10h18 M5 10v8 M9.5 10v8 M14.5 10v8 M19 10v8 M3 20h18 M12 3l9 5H3z",
 "card":"M3 6h18v12H3z M3 10h18 M7 15h4",
 "bolt":"M13 2L5 14h6l-1 8 8-12h-6z",
 "plane":"M3 14l7-2 4-8h2l-1 7 5-1 1 2-6 3-2 6h-2l1-5-7 2z",
 "tag":"M3 12V4h8l10 10-8 8z M7.5 7.5h.01",
 "box":"M3 7l9-4 9 4v10l-9 4-9-4z M3 7l9 4 9-4 M12 11v10",
 "phone":"M7 2h10v20H7z M11 18h2",
 "chat":"M4 5h16v11H9l-5 4z",
 "check":"M5 12l5 5 9-10",
 "search":"M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14z M20 20l-4-4",
 "settings":"M4 7h9 M17 7h3 M4 17h3 M11 17h9 M15 5v4 M9 15v4",
 "compose":"M4 20h4L19 9l-4-4L4 16z M13 7l4 4",
 "back":"M15 5l-7 7 7 7",
 "pin":"M9 3h6l-1 6 4 4H6l4-4z M12 13v8",
 "send":"M4 12l16-8-6 16-3-7z",
 "chevron":"M9 5l7 7-7 7",
 "shield":"M12 3l7 3v6c0 4.5-3 7.5-7 9-4-1.5-7-4.5-7-9V6z",
 "backup":"M12 4v11 M7 10l5 5 5-5 M4 20h16",
 "import":"M12 3v12 M7 10l5 5 5-5 M4 15v5h16v-5",
 "block":"M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M6 6l12 12",
 "nav_inbox":"M4 13h4l2 3h4l2-3h4 M6 4h12l2 9v7H4v-7z",
 "nav_money":"M3 7h15a3 3 0 0 1 3 3v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z M3 7l12-3v3 M16 14h2",
 "nav_codes":"M5 11h14v10H5z M8 11V7a4 4 0 0 1 8 0v4 M12 15v2",
 "nav_plans":"M4 6h16v14H4z M4 10h16 M8 3v5 M16 3v5",
 "close":"M6 6l12 12 M18 6L6 18",
 "copy":"M8 8h12v12H8z M4 16V4h12",
 "trash":"M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1-13",
 "more":"M12 5h.01 M12 12h.01 M12 19h.01",
 "moon":"M20 14A8 8 0 0 1 10 4a8 8 0 1 0 10 10z",
 "bell":"M6 16V11a6 6 0 0 1 12 0v5l2 2H4z M10 20h4",
 "folder":"M3 6h6l2 2h10v11H3z",
 "clock":"M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M12 7v5l3 2",
 "plus":"M12 5v14 M5 12h14",
 "image":"M4 5h16v14H4z M4 16l5-5 4 4 3-3 4 4",
 "sim":"M6 3h8l4 4v14H6z M9 12h6v6H9z",
 "move":"M4 8h13 M13 4l4 4-4 4 M20 16H7 M11 12l-4 4 4 4",
 "eye":"M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z",
 "eye_off":"M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z M4 4L20 20",
}
d = os.path.join(root, "drawable")
for name, path in icons.items():
    w = "3" if name == "more" else "2"
    open(os.path.join(d, f"ic_{name}.xml"), "w").write(f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">
  <path android:pathData="{path}" android:fillColor="#00000000" android:strokeColor="#FF151826" android:strokeWidth="{w}" android:strokeLineCap="round" android:strokeLineJoin="round"/>
</vector>
''')
# notification icon (white, status bar)
open(os.path.join(d, "ic_notif.xml"), "w").write('''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">
  <path android:pathData="M4 5h16v11H9l-5 4z" android:fillColor="#00000000" android:strokeColor="#FFFFFFFF" android:strokeWidth="2" android:strokeLineJoin="round"/>
  <path android:pathData="M8 9h8 M8 12h5" android:strokeColor="#FFFFFFFF" android:strokeWidth="2" android:strokeLineCap="round"/>
</vector>
''')
# The launcher icon (since 0.7) is made from your artwork by tools/icon_envelope.py and tools/icon_compose.py,
# with its gradient and monochrome layer hand-written in res/drawable. This script leaves them alone.
for n in ("ic_launcher", "ic_launcher_round"):
    open(os.path.join(root, "mipmap-anydpi-v26", n + ".xml"), "w").write('''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
  <background android:drawable="@drawable/ic_launcher_bg"/>
  <foreground android:drawable="@drawable/ic_launcher_fg"/>
  <monochrome android:drawable="@drawable/ic_launcher_mono"/>
</adaptive-icon>
''')
