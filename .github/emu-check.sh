#!/bin/bash
# UI audit: walks through the main screens and prints a screenshot (base64) of each.
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | sed 's/></>\n</g' > ui.txt; }
center() { grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' '; }
# tap the first node whose text or content-desc matches the regex
tap() { dump; b=$(grep -E "(text|content-desc)=\"$1\"" ui.txt | center); if [ -n "$b" ]; then set -- $b; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); else echo "!! not found: $1"; fi; }
hold() { dump; b=$(grep -E "(text|content-desc)=\"$1\"" ui.txt | center); if [ -n "$b" ]; then set -- $b; x=$(( ($1+$3)/2 )); y=$(( ($2+$4)/2 )); adb shell input swipe $x $y $x $y 900; else echo "!! not found: $1"; fi; }
read W H < <(adb shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1 | tr x " ")
echo "screen $W x $H"
up() { adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/4)) 400; sleep 2; }
down() { adb shell input swipe $((W/2)) $((H/4)) $((W/2)) $((H*3/4)) 400; sleep 2; }
back() { adb shell input keyevent 4; sleep 3; }
shot() {
  sleep "${2:-3}"
  adb exec-out screencap -p > s.png
  echo "##### SHOT $1"; base64 -w0 s.png; echo; echo "##### END $1"
  dump; echo "##### TEXT $1"; grep -oE '(text|content-desc)="[^"]+"' ui.txt | head -60
}
apk=$(ls app/build/outputs/apk/preview/*.apk | head -1)
pkg=com.daveans.frequency.preview
adb shell cmd uimode night yes
adb install -r -g "$apk"
adb logcat -c
adb shell monkey -p $pkg -c android.intent.category.LAUNCHER 1
shot 01-home-first 25
tap "Try again"; shot 01b-home-retry 12
up; shot 02-home-scrolled 2
up; up; shot 03-home-bottom 2
down; down; down; down
tap "Search"; shot 04-search-empty
dump; b=$(grep 'android.widget.EditText' ui.txt | center); set -- $b; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 1
adb shell input text "eminem"; shot 05-search-typing 5
adb shell input keyevent 66; shot 06-search-results 8
up; shot 07-search-results-scrolled 2
down; down
tap "Songs"; shot 08-search-songs 6
hold "[^\"]* • [0-9]+:[0-9]+"; shot 09-song-options 3
back
tap "[^\"]* • [0-9]+:[0-9]+"; shot 10-mini-player 12
dump; b=$(grep -E 'content-desc="(Pause|Play)"' ui.txt | center); set -- $b; adb shell input tap $((W/3)) $(( ($2+$4)/2 )); shot 11-player 4
tap "Lyrics"; shot 12-lyrics 6; back
tap "Up next"; shot 13-up-next 3; back
tap "Comments[^\"]*"; shot 14-comments 6; back
tap "More"; shot 15-player-more 3
tap "Equalizer"; shot 16-equalizer 3; back
tap "More"; sleep 2; tap "Sleep timer"; shot 17-sleep 3; back
tap "More"; sleep 2; tap "Song details"; shot 18-details 3; back
tap "Close player"; sleep 3
tap "Search"; sleep 3; shot 18b-search-back 2
tap "All"; sleep 5; shot 18c-search-all 2; up; shot 18d-search-all-scrolled 2; down
tap "Eminem"; shot 19-artist 8
up; shot 20-artist-scrolled 2
up; up; shot 21-artist-bottom 2
back
tap "Albums"; sleep 6; tap "[^\"]* • [0-9]{4}"; shot 22-album 8; back
tap "Playlists"; sleep 6; dump; b=$(grep -E 'text="[^"]+"' ui.txt | sed -n '12p' | center); set -- $b; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); shot 23-playlist 8; back
tap "Library"; shot 24-library 3
tap "Liked songs"; shot 25-liked 3; back
tap "Downloaded"; shot 26-downloads 3; back
tap "Account menu"; shot 27-account 3
tap "Listening history"; shot 28-history 3; back
tap "Account menu"; sleep 2; tap "Settings"; shot 29-settings 3
up; shot 30-settings-2 2
up; up; shot 31-settings-3 2
back
tap "Home"; sleep 3
adb shell cmd uimode night no; shot 32-home-light 6
up; shot 33-home-light-scrolled 2
echo "##### logcat errors"; adb logcat -d | grep -iE "exception|error|frequency" | grep -v "^.*chatty" | tail -80
