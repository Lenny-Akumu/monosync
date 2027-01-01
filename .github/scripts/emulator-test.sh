#!/bin/bash
# Launches the debug APK in classic and glass styles, collects screenshots and logs.
set -x
PKG=ua.monosync.app.debug
ACT=$PKG/ua.monosync.ui.MainActivity
OUT=emu-out
mkdir -p $OUT
adb root || true
sleep 3
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb shell settings put global hidden_api_policy 1 || true

run() {
  name=$1; shift
  adb shell pm clear $PKG
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
  adb shell 'rm -f /data/anr/*' || true
  adb logcat -c; adb logcat -b crash -c || true
  adb shell am start -W -n $ACT "$@"
  sleep 20
  adb exec-out screencap -p > $OUT/$name.png
  adb shell pidof $PKG > $OUT/$name-pid.txt || echo "NOT RUNNING" > $OUT/$name-pid.txt
  adb shell dumpsys activity activities | grep -i -E "mResumedActivity|topResumedActivity" > $OUT/$name-top.txt || true
  adb logcat -d > $OUT/$name-logcat.txt
  adb logcat -b crash -d > $OUT/$name-crash.txt || true
  echo "===== $name: pid ====="; cat $OUT/$name-pid.txt; cat $OUT/$name-top.txt
  echo "===== $name: crash buffer ====="; cat $OUT/$name-crash.txt
  echo "===== $name: ANR traces ====="
  adb shell 'ls -la /data/anr/' || true
  adb shell 'for f in /data/anr/anr_*; do [ -f "$f" ] && cat "$f"; done' > $OUT/$name-anr.txt || true
  grep -n -A80 '"main"' $OUT/$name-anr.txt | head -120
  echo "===== $name: png gzip base64 ====="
  { set +x; } 2>/dev/null
  echo "PNGB64-BEGIN $name"; gzip -c $OUT/$name.png | base64 -w0; echo; echo "PNGB64-END $name"
  set -x
  echo "===== $name: AndroidRuntime ====="
  grep -E "AndroidRuntime|FATAL|monosync" $OUT/$name-logcat.txt | grep -v -E "^\s*$" | head -300
}

# "wide": the lock, jars and operations; "loans": credits and copies; "days": insights and cash; "sides": exchange with a PC and the phone on its side; "store": pictures for stores; "main": the rest.
PART=${1:-main}
shot() {
  { set +x; } 2>/dev/null
  adb exec-out screencap -p > $OUT/$1.png
  echo "PNGB64-BEGIN $1"; gzip -c $OUT/$1.png | base64 -w0; echo; echo "PNGB64-END $1"
  set -x
}
at() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml $OUT/ui.xml >/dev/null; python3 .github/scripts/ui-at.py $OUT/ui.xml "$1"; }
# Scrolls down until the element is well above the menu.
seek() {
  for i in $(seq 18); do
    P=$(at "$1") && [ "${P#* }" -lt 500 ] && { echo $P; return 0; }
    adb shell input swipe 160 460 160 260 400; sleep 1
  done
  return 1
}
if [ "$PART" = main ]; then
run intro
at "^(Hi! This is monosync|Привіт! Це monosync)$" || { echo "INTRO MISSING"; exit 1; }
for i in access banks design; do adb shell input tap $(at "^(Next|Далі|Later|Пізніше)$"); sleep 2; shot intro-$i; done
at "^(Pick a design|Обери дизайн)$" || { echo "INTRO STUCK"; exit 1; }
adb shell input tap $(at "^(Done|Готово)$"); sleep 3; shot intro-done
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 6
! at "^(Hi! This is monosync|Привіт! Це monosync)$" || { echo "INTRO CAME BACK"; exit 1; }
echo "INTRO OK"
run classic --es monosync.style classic
run glass --es monosync.style glass
adb logcat -b crash -c || true
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
for look in "cash-light premium light" "cash-card premium dark" "demo-classic classic light" "demo-bento bento light" "demo-glass glass light"; do
  set -- $look
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $2 --es theme $3 --ez token true
  sleep 12
  shot $1
done
# Sync button: long press opens the period menu, "own period" opens a dialog.
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui.xml
XY=$(python3 -c "
import re
s=open('$OUT/ui.xml').read()
m=re.search(r'content-desc=\"(?:Sync|Синхрон)[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s)
a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)")
adb shell input swipe $XY $XY 900
sleep 3
shot sync-menu
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui.xml
grep -q "For 6 months\|За 6 місяців" $OUT/ui.xml || { echo "SYNC MENU MISSING"; exit 1; }
adb shell pidof $PKG || { echo "DEMO CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
# The name of the app fills while something loads.
for look in "title-pc premium dark pc" "title-bad glass light bad" "title-file classic light file"; do
  set -- $look
  adb shell am force-stop $PKG; adb logcat -c
  adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $2 --es theme $3 --ez token true --es load $4
  sleep 18; shot $1
  for i in $(seq 25); do adb logcat -d -s monosync | grep -q "TITLE $4 over" && break; sleep 1; done
  shot $1-end; sleep 3; shot $1-off
  adb logcat -d -s monosync | grep -q "TITLE $4 over" && timeout 20 adb shell pidof $PKG || { echo "TITLE FAILED"; adb logcat -b crash -d | tail -60; exit 1; }
done
echo "TITLE OK"
# Card order: long press on a card, "reorder", then drag the first row by its handle.
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --ez token false
sleep 10
P=$(at "^(Чорна|Black)$"); adb shell input swipe $P $P 900; sleep 2
adb shell input tap $(at "Reorder cards|Змінити порядок"); sleep 2
A=$(at "(Drag|Перетягнути) Чорна"); B=$(at "(Drag|Перетягнути) Біла")
adb shell input swipe $A ${B% *} $((${B#* } + 20)) 1500; sleep 2
shot reorder
A=$(at "(Drag|Перетягнути) Чорна"); B=$(at "(Drag|Перетягнути) Біла")
[ ${A#* } -gt ${B#* } ] || { echo "DRAG FAILED: $A / $B"; exit 1; }
echo "DRAG OK"
# Cash card leaned by a fixed amount.
for way in "lean-left dark -0.9,0.4" "lean-right dark 0.6,-0.5" "lean-far dark 1,1" "lean-far2 dark -1,-1"; do
  set -- $way
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme $2 --es lean "$3" --ez token true
  sleep 7
  shot $1
  timeout 20 adb shell pidof $PKG || { echo "LEAN CRASHED"; timeout 20 adb logcat -b crash -d | tail -80; exit 1; }
done
echo "LEAN OK"
for look in "bento light" "bento dark" "premium light" "premium dark" "classic dark" "glass dark"; do set -- $look
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $1 --es theme $2 --ez token true; sleep 9; shot theme-$1-$2
  for page in transactions settings appearance; do adb shell am start -W -n $ACT --es open $page; sleep 4; shot theme-$1-$2-$page; done
done
at "^(Світла|Light)$" || { echo "THEME CHOICE MISSING"; exit 1; }
echo "THEMES OK"
# Widgets on a tiny home screen: every content, several sizes, themes and colours.
adb shell appwidget grantbind --package $PKG --user 0
widgets() {
  name=$1; shift
  adb shell am force-stop $PKG
  adb shell "am start -W -n $PKG/ua.monosync.WidgetsActivity $*"
  sleep 14
  shot widgets-$name
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml $OUT/widgets-$name.xml >/dev/null
  timeout 20 adb shell pidof $PKG || { echo "WIDGETS CRASHED"; timeout 20 adb logcat -b crash -d | tail -80; exit 1; }
  # A picture that is too big or a broken layout shows the launcher's stub text.
  ! grep -q "Can.t load widget\|Problem loading widget\|Can.t show content" $OUT/widgets-$name.xml || { echo "WIDGET BROKEN: $name"; adb logcat -d | grep -i "glance\|appwidget" | tail -60; exit 1; }
}
SMALL="FREE:148x148,SUBSCRIPTIONS:148x148;DAY_LIMIT:148x148,PAYDAY:148x148;JAR:148x148,RATES:148x148;ACTIONS:304x72;TIP:304x148"
WIDE="WEEK:304x148;HEAT:304x148;COMPARE:304x148;BUDGETS:304x130"
adb shell cmd uimode night no
widgets small "--es rows '$SMALL'"
# Dark theme without touching the widgets: the launcher has to recolour them itself.
adb shell cmd uimode night yes; sleep 4; shot widgets-small-dark
widgets wide "--es rows '$WIDE' --es style COLOR"
adb shell cmd uimode night no; sleep 4; shot widgets-wide-light
widgets violet "--es rows '$SMALL' --es color VIOLET"
widgets orange "--es rows '$WIDE' --es color ORANGE --es style COLOR"
widgets clear "--es rows '$SMALL' --es color GREEN --es style CLEAR"
widgets tiny "--es rows 'DAY_LIMIT:70x70,PAYDAY:70x70,WEEK:70x70,HEAT:70x70;CARD:70x70,JAR:70x70,RATES:70x70,COMPARE:70x70;ACTIONS:70x70,TIP:70x70,BUDGETS:70x70,BALANCE:70x70;DAY_LIMIT:148x60,JAR:148x60;WEEK:148x60,HEAT:148x60;CARD:148x60,PAYDAY:148x60;BUDGETS:70x148,DAY_LIMIT:70x148,ACTIONS:70x148,JAR:70x148'"
widgets half "--es rows 'WEEK:148x148,HEAT:148x148;COMPARE:148x148,BUDGETS:148x148;CARD:148x100,TIP:148x100;ACTIONS:148x148'"
widgets card "--es rows 'CARD:304x170;CARD:304x340' --es skin anim:ukraine"
widgets note "--es rows 'CARD:304x170;CARD:148x100' --es skin note:uah"
widgets big1 "--es rows 'DAY_LIMIT:304x290;HEAT:304x290'"
widgets big2 "--es rows 'WEEK:304x290;COMPARE:304x290'"
widgets big3 "--es rows 'BUDGETS:304x290;JAR:304x290'"
widgets big4 "--es rows 'TIP:304x290;RATES:304x140;ACTIONS:304x140'"
widgets huge "--es rows 'HEAT:304x560'"
echo "WIDGETS OK"
# Settings of a widget added from its own entry.
adb logcat -c
widgets setup "--es rows 'DAY_LIMIT:148x148'"
ID=$(adb logcat -d -s monosync | sed -n 's/.*WIDGET-ID \([0-9]*\) DAY_LIMIT.*/\1/p' | tail -1)
adb shell am start -W -n $PKG/ua.monosync.widget.WidgetConfigActivity --ei appWidgetId $ID; sleep 5; shot config
adb shell input tap $(at "Violet|Фіолетовий"); sleep 1; shot config-color
adb shell input tap $(at "^(Done|Готово)$"); sleep 5; shot widgets-setup-done
# Buttons of the quick actions open their own places.
adb shell am start -W -n $ACT --es open add; sleep 6; shot receipt-ask
M=$(at "^(Fill in by hand|Заповнити вручну)$") || { echo "RECEIPT OFFER MISSING"; exit 1; }
adb shell input tap $(at "^(Don.t show again|Не показувати знову)$"); sleep 1
adb shell input tap $(at "^(Fill in by hand|Заповнити вручну)$"); sleep 3; shot open-add
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open add; sleep 8; shot open-add-again
! at "^(Don.t show again|Не показувати знову)$" || { echo "RECEIPT OFFER CAME BACK"; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open chat; sleep 8; shot open-chat
adb shell am start -W -n $ACT --es open receipt; sleep 6; shot open-receipt
N=$(at "^(Don.t allow|Не дозволяти)$") && adb shell input tap $N; sleep 1
timeout 20 adb shell pidof $PKG || { echo "OPEN CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
fi
if [ "$PART" = store ]; then
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
# Pictures for app stores and README: 448x997 dp like a big phone, a clean status bar. The emulator allows 1080x1920 at most.
adb shell wm size 864x1920; adb shell wm density 308; sleep 3
adb shell settings put global sysui_demo_allowed 1
bar() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
bar enter; bar clock -e hhmm 1200; bar notifications -e visible false; bar battery -e level 100 -e plugged false; bar network -e wifi show -e level 4 -e mobile hide
for lang in uk-UA en-US; do
  adb shell am force-stop $PKG; adb shell cmd locale set-app-locales $PKG --user 0 --locales $lang
  for look in "card premium dark" "bento bento dark" "light premium light" "glass glass light"; do
    set -- $look
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $2 --es theme $3 --ez token true --ez insights true
    sleep 14; shot store-${lang%-*}-$1
    if [ $1 = card ]; then adb shell input tap $(at "^(Analytics|Аналітика)$"); sleep 5; shot store-${lang%-*}-analytics; fi
  done
  for page in subscriptions year; do adb shell am start -W -n $ACT --es open $page; sleep 8; shot store-${lang%-*}-$page; adb shell input keyevent 4; sleep 2; done
done
bar exit; adb shell wm size reset; adb shell wm density reset
echo "STORE OK"
exit 0
fi
if [ "$PART" = wide ]; then
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
# Two taps on the balance hide the sums, two more show them; the lock asks for the code of the phone.
adb shell cmd locale set-app-locales $PKG --user 0 --locales uk-UA
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme light --ez token true; sleep 9
twice() { adb shell "input tap $1 & sleep 0.12; input tap $1; wait"; sleep 2; }
veiled() { at "^••••.₴" >/dev/null; }
B=$(at "^12.48(0,55|1).₴$") || { shot privacy-missing; grep -o 'text="[^"]\+"' $OUT/ui.xml | head -40; echo "BALANCE MISSING"; exit 1; }
for i in 1 2 3 4 5; do twice "$B"; veiled && break; adb shell input keyevent 4; sleep 1; adb shell am start -W -n $ACT; sleep 3; done
shot hush
veiled || { echo "SUMS NOT HIDDEN"; exit 1; }
at "12.48" && { echo "SUMS STILL SEEN"; exit 1; }
adb shell am start -W -n $ACT --es open settings; sleep 4; shot privacy
adb shell input tap $(at "^Приховати суми$"); sleep 2
adb shell locksettings set-pin 1234; sleep 2
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open settings; sleep 6
# No fingerprint without an own code.
adb shell input tap $(at "^Замок на вхід$"); sleep 3; shot lock-code
P=$(at "^PIN, 4–8 цифр$") || { echo "LOCK WITHOUT A CODE"; exit 1; }
adb shell input tap $P; sleep 1; adb shell input text 0427
adb shell input tap $(at "^Ще раз$"); sleep 1; adb shell input text 0427; sleep 1; shot pin-new
adb shell input tap $(at "^Зберегти$"); sleep 4; shot lock-on
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 6; shot locked
at "₴" && { echo "LOCK SHOWS SUMS"; exit 1; }
adb shell input text 1234; adb shell input keyevent 66; sleep 5; shot unlocked
at "₴" || { echo "NOT UNLOCKED"; exit 1; }
adb shell locksettings clear --old 1234; sleep 1
# The user's own PIN, and the demo that hides everything and gives it back.
pinned() { at "^Введи PIN, щоб відкрити$" && ! at "₴" >/dev/null; }
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 6; shot pin-ask
pinned || { echo "PIN NOT ASKED"; exit 1; }
adb shell input text 1111; sleep 3; at "^Неправильний PIN$" || { shot pin-wrong; echo "WRONG PIN PASSED"; exit 1; }
adb shell input text 0427; sleep 4; at "₴" || { shot pin-shut; echo "PIN DOES NOT OPEN"; exit 1; }
adb shell am start -W -n $ACT --es open settings; sleep 4
adb shell input tap $(seek "^Демо-режим$"); sleep 2; shot demo-ask
adb shell input tap $(at "^Увімкнути$"); sleep 10; shot demo-on
at "^Привіт! Це monosync$" || { adb logcat -d -s AndroidRuntime | tail -40; echo "DEMO NOT STARTED"; exit 1; }
adb shell input tap $(at "^Пропустити$"); sleep 4; shot demo-empty
at "12.48" && { echo "DEMO SHOWS DATA"; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open settings; sleep 6
adb shell input tap $(seek "^Твої дані сховані"); sleep 10; shot demo-off
pinned || { echo "DEMO LEFT WITHOUT PIN"; exit 1; }
adb shell input text 0427; sleep 5; shot demo-back
at "12.48" || { echo "DATA NOT BACK AFTER DEMO"; exit 1; }
adb shell am start -W -n $ACT --es open settings; sleep 4
adb shell input tap $(seek "^Свій PIN або пароль$"); sleep 3; adb shell input text 0427; adb shell input tap $(at "^Далі$"); sleep 3
adb shell input tap $(at "^Прибрати код$"); sleep 2
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 6; at "₴" || { echo "LOCK LEFT WITHOUT A CODE"; exit 1; }
echo "PIN AND DEMO OK"
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open errors; sleep 5
adb shell dumpsys shortcut $PKG | grep -c "ShortcutInfo {" || { echo "SHORTCUTS MISSING"; exit 1; }
adb shell am start -W -n $ACT --es open settings; sleep 4
B=$(seek "^Повідомити про помилку$") || { echo "REPORT MISSING"; exit 1; }
adb shell input tap $B; sleep 3; shot report
at "^Відкрити GitHub$" || { echo "REPORT NOT OPEN"; exit 1; }
echo "PRIVACY OK"
# One bank or all of them.
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --ez token true --ez bank true; sleep 9
P=$(at "^ПриватБанк$") || { shot bank-missing; echo "BANK SWITCH MISSING"; exit 1; }
adb shell input tap $P; sleep 2; shot bank-one
! at "^Чорна$" || { echo "OTHER BANK STILL SHOWN"; exit 1; }
adb shell input tap $(at "^Аналітика$"); sleep 3; shot bank-analytics
adb shell input tap $(at "^(All banks|Усі банки)$"); sleep 1
# Labels, shares and debts.
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --ez token true --ez marks true; sleep 9
adb shell am start -W -n $ACT --es open marks; sleep 5; shot marks
P=$(at "^Карпати$") || { echo "LABEL MISSING"; exit 1; }
adb shell input tap $P; sleep 2; shot mark-one
P=$(seek "^(Change days|Змінити дні)$") || { echo "LABEL PAGE MISSING"; exit 1; }
adb shell input tap $P; sleep 2; shot mark-days; adb shell input keyevent BACK; sleep 1
adb shell input keyevent BACK; sleep 1
adb shell input tap $(at "^(Owed to me|Мені винні)$"); sleep 2; shot debts
at "^Максим$" && seek "^(All paid back|Усе повернуто)$" || { echo "DEBTS WRONG"; exit 1; }
for i in 1 2 3; do adb shell input swipe 160 200 160 460 200; done; sleep 1
adb shell input tap $(at "^(Add a debt|Додати борг)$"); sleep 2; shot debt-new
at "^(New debt|Новий борг)$" || { echo "DEBT FORM MISSING"; exit 1; }
P=$(seek "^Пузата хата$") && { adb shell input tap $P; sleep 3; shot mark-op; }
adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|Java Heap|Native Heap:|Graphics" || true
echo "MARKS OK"
# The rest of the checks expect one bank.
adb shell pm clear $PKG; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
echo "BANKS OK"
# Budget page in Ukrainian: the longest labels in the narrowest tiles.
adb shell cmd locale set-app-locales $PKG --user 0 --locales uk-UA
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true; sleep 9
adb shell input tap $(at "^Аналітика$"); sleep 3; shot analytics
B=$(seek "^Бюджет$") || { echo "BUDGET PANEL MISSING"; exit 1; }
shot analytics-more
adb shell input tap $B; sleep 3; shot budget
at "^лишилось$" || { echo "BUDGET PAGE MISSING"; exit 1; }
# Envelopes: "more" raises the limit at once.
adb shell am start -W -n $ACT --es open budgets; sleep 5; shot budgets
B=$(seek "^Більше$") || { echo "ENVELOPES MISSING"; exit 1; }
cp $OUT/ui.xml $OUT/before.xml; adb shell input tap $B; sleep 2; at "^Більше$"
python3 - $OUT/before.xml $OUT/ui.xml <<'PY' || { echo "BUDGET NOT CHANGED"; exit 1; }
import re, sys
a, b = (re.findall(r'text="([^"]*₴)"', open(f).read()) for f in sys.argv[1:])
sys.exit(a == b)
PY
echo "BUDGETS OK"
# Cards, jars, subscriptions and a transfer between own cards.
adb shell am start -W -n $ACT --es open accounts; sleep 4; shot cards
at "^Долар США$|^Долар$" || { echo "CARDS PAGE MISSING"; exit 1; }
adb shell am start -W -n $ACT --es open salary; sleep 4; shot salary
at "^Орієнтовні числа місяця$" || { echo "SALARY PAGE MISSING"; exit 1; }
adb shell input tap $(at "^Є аванс$"); sleep 2; shot salary-advance
at "^Сума авансу" || { echo "ADVANCE MISSING"; exit 1; }
adb shell input tap $(at "^За ставкою$"); sleep 2; shot salary-rate
at "^Робочі дні$" || { echo "RATE MISSING"; exit 1; }
adb shell input keyevent BACK; sleep 1
adb shell am start -W -n $ACT --es open jars; sleep 4; shot jars
at "^Відкладено$" || { echo "JARS PAGE MISSING"; exit 1; }
adb shell input tap $(at "^Вигляд: банка$"); sleep 5; shot jars-glass
adb shell settings put global animator_duration_scale 1
for n in "right -5:8:2" "left 6:6:2" "over 1:-9:1"; do set -- $n
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true; sleep 9
  adb shell am start -W -n $ACT --es open jars; sleep 4; timeout 20 adb emu sensor set acceleration $2 || true; sleep 5; shot pour-$1
done
timeout 20 adb emu sensor set acceleration 0:9.8:0 || true
at "^46%$" || { echo "JARS NOT DRAWN"; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open jars; sleep 7
at "^Відкладено$" && at "^46%$" && ! at "^ще " || { shot jars-again; echo "JARS VIEW FORGOTTEN"; exit 1; }
adb shell input tap $(at "^Вигляд: боковий графік$"); sleep 1
adb shell am start -W -n $ACT --es open subscriptions; sleep 4; shot subs
at "^На місяць$" || { echo "SUBS PAGE MISSING"; exit 1; }
adb shell input tap $(seek "^Коли нагадати$"); sleep 3
adb shell input tap $(at "^За 1 день$"); sleep 1; shot subs-remind
adb shell input tap $(at "^Готово$"); sleep 3; shot subs-reminded
at "^За 3 дні, за 1 день$" || { echo "REMINDERS NOT KEPT"; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open subscriptions; sleep 5
adb shell input tap $(at "^Додати підписку$"); sleep 3; shot subs-add
at "^Вибери витрату, яка повторюється$" || { echo "SUB PICKER MISSING"; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open subscriptions; sleep 4
adb shell input tap $(seek "^Netflix$"); sleep 3
at "^Літера$" || adb shell input tap $(seek "^через ") ; sleep 3; shot sub-edit
at "^Літера$" || { echo "SUB ICONS MISSING"; exit 1; }
echo "SUB ICONS OK"
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 7
adb shell input tap $(at "^Фінанси$"); sleep 3
adb shell input tap $(seek "^На картку Долар$"); sleep 3; shot move
at "^Зараховано$" && at "^1 . = 48,78 ₴$" || { echo "TRANSFER CARDS MISSING"; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 7
adb shell input tap $(at "^Фінанси$"); sleep 3
adb shell input tap $(seek "^Поповнення «Відпустка»$"); sleep 5; shot jar-move
at "^Поповнено$" && at "^46%$" || { echo "JAR MISSING IN TRANSFER"; exit 1; }
adb shell am start -W -n $ACT --es open jars; sleep 4
adb shell input tap $(at "^Змінити колір$"); sleep 4; shot jar-color
at "^Колір банки$" || { echo "JAR COLOR MISSING"; exit 1; }
# "Add" under the second card adds to that card.
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true; sleep 9
adb shell input swipe 280 180 40 180 200; sleep 2
adb shell input tap $(at "^Додати$"); sleep 3; shot receipt-ask
adb shell input tap $(at "^Не показувати знову$"); sleep 1; adb shell input tap $(at "^Заповнити вручну$"); sleep 3; shot add-second
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 2; shot add-tiles
seek "^Біла$" || { echo "ADD IGNORES THE CARD"; exit 1; }
echo "ADD CARD OK"
# Several categories, and a question about a category of one's own, in every design.
for look in "premium dark" "glass light" "classic light"; do
  set -- $look
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $1 --es theme $2 --ez token true --ez vape true; sleep 9
  adb shell input tap $(at "^Фінанси$"); sleep 3; shot sort-$1
  at "^Кредити$" || { echo "FINANCE MENU DOES NOT FIT"; exit 1; }
  at "VapeCity: це «Вейпи»" || { echo "SORT QUESTION MISSING"; exit 1; }
  adb shell input tap $(at "^VapeCity$"); sleep 3; shot op-$1
  adb shell input tap $(at "^Категорії$"); sleep 2; shot op-categories-$1
done
adb shell input tap $(at "^Так$"); sleep 1; adb shell input tap $(at "^Готівка$|^Кафе"); sleep 1; shot op-two
at "^Готово · 2$" || { echo "ONLY ONE CATEGORY"; exit 1; }
adb shell input keyevent 4; sleep 1
for tile in Рахунок Дата Тип Коментар; do adb shell input tap $(at "^$tile$"); sleep 2; shot op-$tile; adb shell input keyevent 4; sleep 1; at "^Рахунок$" && at "^Дата$" || { adb shell input keyevent 4; sleep 1; }; done
adb shell input swipe 160 500 160 150 400; sleep 1
adb shell input tap $(at "^Ще$"); sleep 2; shot op-more
at "^Видалити$" || { echo "OPERATION MENU MISSING"; exit 1; }
adb shell input keyevent 4; sleep 1; at "^Зберегти$" || { adb shell input swipe 160 500 160 150 400; sleep 1; }; adb shell input tap $(at "^Зберегти$"); sleep 2; shot op-saved
at "Вейпи, " || at ", Вейпи" || { echo "CATEGORIES NOT SAVED"; exit 1; }
timeout 20 adb shell pidof $PKG || { echo "OPERATION CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
echo "OPERATION OK"
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true --ez vape true; sleep 8
adb shell am start -W -n $ACT --es open categories; sleep 3; shot categories
adb shell input tap $(at "^Вейпи$"); sleep 3; shot category-icons
at "^Сигарети$" || { echo "CATEGORY ICONS MISSING"; exit 1; }
# The choice menu: a sheet, the new choice stays.
for th in "premium light" "premium dark" "classic light" "bento dark" "glass dark"; do set -- $th
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $1 --es theme $2 --ez token true; sleep 8
  adb shell am start -W -n $ACT --es open mono; sleep 4; adb shell input tap $(at "^(1 день|3 дні|7 днів|14 днів|31 день|3 місяці|6 місяців|рік)$"); sleep 2; shot pick-$1-$2
  at "^Скільки історії завантажити$" && at "^14 днів$" || { echo "CHOICE MENU MISSING"; exit 1; }
done
adb shell input tap $(at "^14 днів$"); sleep 3; shot pick-done
at "^Скільки історії завантажити$" && { echo "CHOICE MENU STAYS"; exit 1; }
at "^14 днів$" || { echo "CHOICE LOST"; exit 1; }
adb shell am start -W -n $ACT --es open transactions; sleep 4; for i in 1 2 3 4; do at "^Категорія$" && break; adb shell input swipe 280 180 80 180 300; sleep 1; done; adb shell input tap $(at "^Категорія$"); sleep 2; shot pick-category
at "^Усі категорії$" || { echo "CATEGORY CHOICE MISSING"; exit 1; }
exit 0
fi
if [ "$PART" = loans ]; then
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell cmd locale set-app-locales $PKG --user 0 --locales uk-UA
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme light --ez token true; sleep 9
# A credit: empty page, the form, the card with payments.
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open loans; sleep 8; shot loans-empty
adb shell input tap $(at "^Додати$"); sleep 3; shot loan-form
at "^Новий кредит$" || { echo "LOAN FORM MISSING"; exit 1; }
at "^Зберегти$" || { echo "LOAN BUTTONS OFF SCREEN"; exit 1; }
adb shell settings put secure show_ime_with_hard_keyboard 1
P=$(at "^Назва$"); adb shell input tap $((${P% *} + 60)) $((${P#* } + 36)); sleep 4; shot loan-typing
adb shell dumpsys input_method | grep -q "mInputShown=true" || { echo "KEYBOARD DID NOT OPEN"; exit 1; }
at "^Зберегти$" || { echo "LOAN BUTTONS UNDER THE KEYBOARD"; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true --ez loans true; sleep 9
adb shell am start -W -n $ACT --es open loans; sleep 5; shot loans
at "^Лишилось сплатити$" || { echo "LOANS PAGE MISSING"; adb logcat -b crash -d | tail -80; exit 1; }
adb shell input tap $(seek "^Ноутбук$"); sleep 3; shot loan-page
at "^Виплачено$" && ! at "^Зберегти$" || { echo "LOAN PAGE MISSING"; exit 1; }
adb shell input tap $(at "^Платежі$"); sleep 3; shot loan-all
at "^платіж 7$" && ! at "^Історія$" || { echo "LOAN PAYMENTS CLOSED"; exit 1; }
adb shell input tap $(at "^Платежі$"); sleep 2; shot loan-shut
! at "^платіж 7$" || { echo "LOAN PAYMENTS STUCK"; exit 1; }
adb shell input tap $(at "^Змінити кредит$"); sleep 3; shot loan-edit
at "^Зберегти$" || { echo "LOAN PENCIL DEAD"; exit 1; }
echo "LOANS OK"
# One purchase recorded three times: a copy is deleted, the other one is called real.
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true --ez twice true; sleep 9
adb shell am start -W -n $ACT --es open transactions; sleep 5; P=$(seek "Дублікат"); shot doubles
[ -n "$P" ] || { echo "DOUBLES MISSING"; adb logcat -b crash -d | tail -80; exit 1; }
adb shell input tap $(seek "Дублікат"); sleep 3; shot double-ask
at "^Так, це дублікат$" || { echo "DOUBLE QUESTION MISSING"; exit 1; }
adb shell input tap $(at "^Так, це дублікат$"); sleep 4
seek "Дублікат" || { echo "SECOND DOUBLE GONE"; exit 1; }
adb shell input tap $(seek "Дублікат"); sleep 3; adb shell input tap $(at "^Ні$"); sleep 3
adb shell input keyevent 4; sleep 3; shot doubles-done
! at "Дублікат" && at "^Фора$" || { echo "DOUBLES LEFT"; exit 1; }
echo "DOUBLES OK"
exit 0
fi
if [ "$PART" = days ]; then
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell cmd locale set-app-locales $PKG --user 0 --locales uk-UA
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme light --ez token true --ez loans true --ez vape true; sleep 9
# Free money, charges, odd things, the week, the year, files.
adb logcat -b main,events -c
adb shell am force-stop $PKG; timeout 60 adb shell am wait-for-broadcast-idle | tail -1; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --es theme light --ez token true --ez insights true --ez files true --ez news true; sleep 14; shot ahead-classic
adb logcat -d -s monosync | grep "FILES"
adb logcat -d -s monosync | grep -q "FILES copy" || { echo "FILES FAILED"; adb logcat -d | grep -A25 "FILES FAILED" | head -60; exit 1; }
adb logcat -d -s monosync | grep -q "CARDS OK" || { echo "CARDS FAILED"; adb logcat -d | grep -A25 "LIMITS FAILED" | head -40; exit 1; }
adb logcat -d -s monosync | grep -q "LIMITS OK" || { echo "LIMITS FAILED"; adb logcat -d | grep -A25 "LIMITS FAILED" | head -40; exit 1; }
seek "Можна витратити" || { echo "FREE MONEY MISSING"; exit 1; }
shot ahead-classic-more
seek "^Найближчі списання$" || { echo "CHARGES MISSING"; exit 1; }
at "Ноутбук|Ремонт" || { echo "LOANS NOT IN CHARGES"; exit 1; }
adb logcat -b events -d | grep -E "notification_(enqueue|cancel|cancel_all|canceled)|am_kill" | grep $PKG | cut -c1-200
adb shell dumpsys notification --noredact > $OUT/notes.txt
for i in $(seq 6); do grep -q "Схоже на подвійне списання" $OUT/notes.txt && break; sleep 10; adb shell dumpsys notification --noredact > $OUT/notes.txt; done
grep -q "Схоже на подвійне списання" $OUT/notes.txt || { echo "ODD NEWS MISSING"; grep -E "pkg=$PKG|android.title" $OUT/notes.txt | head -30; adb logcat -d -s monosync NotificationService | tail -30; exit 1; }
for i in $(seq 12); do grep -q "Статистика за цей тиждень" $OUT/notes.txt && break; sleep 10; adb shell dumpsys notification --noredact > $OUT/notes.txt; done
grep -q "Статистика за цей тиждень" $OUT/notes.txt || { echo "WEEK NEWS MISSING"; adb shell dumpsys jobscheduler ua.monosync.app.debug | head -60; adb logcat -d | grep -i "WM-\|WeekWorker" | tail -20; exit 1; }
for look in "ahead-bento bento light" "ahead-glass glass light" "ahead-light premium light" "ahead-card premium dark"; do
  set -- $look
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $2 --es theme $3 --ez token true; sleep 9
  at "^Пошук$" > /dev/null || { echo "SEARCH BUTTON MISSING: $1"; exit 1; }
  seek "Можна витратити" || { echo "FREE MONEY MISSING: $1"; exit 1; }
  shot $1
done
adb shell am start -W -n $ACT --es open week; sleep 4; shot week
at "^Витрачено за тиждень$" || { echo "WEEK PAGE MISSING"; exit 1; }
adb shell input swipe 160 500 160 200 400; sleep 2; shot week-more
adb shell am start -W -n $ACT --es open export; sleep 4; shot export
adb shell am start -W -n $ACT --es open backup; sleep 4; shot backup
adb shell am start -W -n $ACT --es open subscriptions; sleep 4; shot subs-loans
adb shell am start -W -n $ACT --es open search; sleep 4; shot find
adb shell input text "2499"; sleep 3; shot find-sum
at "^Операції · 2" || { echo "GLOBAL SEARCH: OPERATIONS MISSING"; exit 1; }
adb shell input tap $(at "^Очистити$"); sleep 1; adb shell input text "pbvjdf%ssrjyrf"; sleep 3; shot find-setting
adb shell input tap $(at "^Зимова іконка$"); sleep 3; shot find-open
at "^Оформлення$" || { echo "GLOBAL SEARCH: SETTING NOT OPENED"; exit 1; }
adb shell am start -W -n $ACT --es open transactions; sleep 4; shot limit-row
adb shell input tap $(at "^Пошук за назвою"); sleep 2; adb shell input text "2499"; sleep 2; adb shell input keyevent 4; sleep 1; shot search
at "^Знайдено: 2" || { echo "SEARCH FAILED"; exit 1; }
adb shell input tap $(at "^Очистити$"); sleep 1; adb shell input tap $(at "^Пошук за назвою"); sleep 1
adb shell input text "$(adb shell date +%d.%m.%Y)"; sleep 2; adb shell input keyevent 4; sleep 1; shot search-day
at "^Знайдено: " || { echo "DATE SEARCH FAILED"; exit 1; }
adb shell input tap $(at "^Очистити$"); sleep 1; adb shell input keyevent 4; sleep 1
adb shell am start -W -n $ACT --es open transactions; sleep 4
for i in 1 2 3; do P=$(at "^Дата$") && break; Y=$(at "^Усі$" | cut -d' ' -f2); adb shell input swipe 280 ${Y:-200} 60 ${Y:-200} 300; sleep 1; done
[ -n "$P" ] || { echo "PERIOD FILTER MISSING"; exit 1; }
adb shell input tap $P; sleep 3; shot period
adb shell input tap $(at "^Місяці$"); sleep 2; shot period-months
at "^Січень$" || { echo "PERIOD MONTHS MISSING"; exit 1; }
adb shell input tap $(at "^Цей місяць$"); sleep 1; adb shell input tap $(at "^Показати$"); sleep 2; shot period-done
# Pulling the home page down, then a salary that has not come.
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 7
adb shell input swipe 160 180 160 520 700; sleep 1; shot pull; sleep 4
timeout 20 adb shell pidof $PKG || { echo "PULL CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true --ez payday true; sleep 12; shot pay-ask
at "^Чи прийшла зарплата?$" || at "Чи прийшла зарплата" || { echo "SALARY QUESTION MISSING"; exit 1; }
adb shell dumpsys notification --noredact | grep -q "Чи прийшла зарплата" || { echo "SALARY NEWS MISSING"; exit 1; }
at "^Цього разу не буде$" || { echo "SALARY BUTTONS OFF SCREEN"; exit 1; }
adb shell input tap $(at "^Цього разу не буде$"); sleep 3; shot pay-skip
at "Чи прийшла зарплата" && { echo "SALARY QUESTION STAYS"; exit 1; }
echo "SALARY QUESTION OK"
# The converter with the real rates of all three sources.
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 12
at "^Валюти$" || { echo "RATES MISSING ON HOME"; exit 1; }
shot rates-home
adb shell input tap $(at "^Валюти$"); sleep 5; shot rates
for name in "^monobank$" "^НБУ$" "^Світовий курс$"; do at "$name" || { echo "RATE SOURCE MISSING: $name"; exit 1; }; done
[ "$(grep -o 'text="1 € = [0-9]*,[0-9]* ₴"' $OUT/ui.xml | wc -l)" -ge 3 ] || { echo "RATES NOT LOADED"; grep -o 'text="[^"]*"' $OUT/ui.xml | head -40; exit 1; }
adb shell input tap $(at "^НБУ$"); sleep 2; shot rates-nbu
adb shell input tap $(at "^EUR$"); sleep 2; shot rates-list
at "^Українська гривня$" || { echo "CURRENCY LIST MISSING"; exit 1; }
adb shell input keyevent 4; sleep 1
echo "RATES OK"
adb shell am force-stop $PKG; adb shell am start -W -n $ACT; sleep 8
adb shell input tap $(at "^Аналітика$"); sleep 4; shot year-banner
case $(date +%m%d) in 121[5-9]|12[23]?|010?|011[0-5]) at "^Дивитись$" || { echo "YEAR BANNER MISSING"; exit 1; };; esac
adb shell am start -W -n $ACT --es open year; sleep 3; shot year-1
! at "^Поділитись$" || { echo "YEAR SKIPPED TO THE END"; exit 1; }
M=$(at "^Вимкнути музику$") && { adb logcat -c; adb shell input tap $M; sleep 2; adb shell input tap $M; sleep 3; shot year-music
  adb logcat -d -s monosync | grep TUNE; adb logcat -d -s monosync | grep -q "TUNE on true" || { echo "MUSIC DID NOT COME BACK"; exit 1; }; }
for i in 2 3 4 5 6 7 8 9 10 11 12; do adb shell input tap 260 300; sleep 2; shot year-$i; done
adb shell input tap $(at "^Поділитись$"); sleep 5; shot year-share
timeout 20 adb shell pidof $PKG || { echo "INSIGHTS CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 1
adb shell am force-stop $PKG
# Sunday evening: the row about the week instead of the way to the chat.
WAS=$(adb shell date +%m%d%H%M%Y.%S); SUN=$(date -d "last sunday" +%m%d2000%Y.00)
adb shell settings put global auto_time 0; adb shell date $SUN; adb shell am start -W -n $ACT; sleep 8
seek "^Статистика за цей тиждень$"; R=$?; shot sunday
adb shell date $WAS; adb shell settings put global auto_time 1
[ $R = 0 ] || { echo "SUNDAY ROW MISSING"; exit 1; }
echo "INSIGHTS OK"
for look in classic bento glass; do
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $look --es theme light --ez token true; sleep 9
  for page in accounts jars subscriptions; do adb shell am start -W -n $ACT --es open $page; sleep 4; shot $look-$page; done
  timeout 20 adb shell pidof $PKG || { echo "PAGES CRASHED: $look"; adb logcat -b crash -d | tail -80; exit 1; }
done
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme light --es accent '\#1F6FFF' --ez token true; sleep 9; shot accent-cash
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --es theme light --es accent system --ez token true; sleep 9; shot accent-system
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style bento --es theme light --es accent '\#FF7A00' --ez token true; sleep 9; shot accent-bento
timeout 20 adb shell pidof $PKG || { echo "ACCENT CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --es theme light --es accent style --ez token true; sleep 9
echo "PAGES OK"
# Cash account: opened with 1 250, an ATM withdrawal adds 500.
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --es theme light --ez token true --ez box true; sleep 10
shot cash-home
adb shell am start -W -n $ACT --es open add; sleep 5
shot cash-new
P=$(at "^Заповнити вручну$") && { adb shell input tap $P; sleep 3; }
for i in 1 2; do at "^Рахунок$" && break; adb shell input keyevent 4; sleep 2; done
adb shell input tap $(at "^Рахунок$"); sleep 2; shot cash-add
at "^Готівка$" || { echo "CASH CHIP MISSING"; exit 1; }
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 2
adb shell am start -W -n $ACT; sleep 3
adb shell input tap $(at "^Фінанси$"); sleep 3; shot cash-operations
grep -q "→ Готівка" $OUT/ui.xml || { adb shell uiautomator dump /sdcard/ui.xml; adb pull /sdcard/ui.xml $OUT/ui.xml; }
grep -q "→ Готівка" $OUT/ui.xml || { echo "ATM NOT MOVED TO CASH"; exit 1; }
adb shell am start -W -n $ACT --es confirm_account cash:UAH; sleep 4; shot cash-account
echo "CASH OK"
# A MoneyGram top-up asks whether it was own cash.
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --es theme light --ez token true --ez moneygram true; sleep 12; shot cash-in
at "^Галерея$" || { echo "NO RECEIPT IN CASH QUESTION"; exit 1; }
adb shell input tap $(at "^Списати з готівки$"); sleep 3
adb shell input tap $(at "^Фінанси$"); sleep 3; shot cash-in-done
at "Готівка → |→ Чорна" || { echo "TOP-UP NOT MOVED FROM CASH"; exit 1; }
adb shell input tap $(at "Готівка → |→ Чорна"); sleep 4; shot cash-in-receipt
adb shell input tap $(at "^Чек$|^Додати чек$"); sleep 2; shot cash-in-photo
at "^Касовий чек або бланк А4" || { echo "NO RECEIPT FOR CASH TOP-UP"; exit 1; }
echo "CASH IN OK"
exit 0
fi
if [ "$PART" = sides ]; then
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell cmd locale set-app-locales $PKG --user 0 --locales uk-UA
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme light --ez token true --ez loans true --ez vape true; sleep 9
# Exchange with a PC: rows, edits, deletions, categories and budgets, both ways.
adb shell am force-stop $PKG; adb logcat -c
adb shell am start -n $PKG/ua.monosync.DemoActivity --es style classic --es theme light --ez token true --ez pc true; sleep 15
adb logcat -d -s monosync | grep PC-SYNC
adb logcat -d -s monosync | grep -q "PC-SYNC done" && ! adb logcat -d -s monosync | grep -q "PC-SYNC.*FAILED" || { echo "PC SYNC FAILED"; adb logcat -d | grep -A25 "PC-SYNC FAILED\|Синхронізація з ПК" | head -60; exit 1; }
adb shell am start -W -n $ACT --es open pc; sleep 4; shot pc-linked
at "^DESKTOP$" || { echo "PC PAGE MISSING"; exit 1; }
adb shell input swipe 160 480 160 200 300; sleep 1
adb shell input tap $(at "^Від.єднати ПК$"); sleep 3; shot pc-setup
at "^Сканувати код$" || { echo "PC NOT UNLINKED"; exit 1; }
echo "PC SYNC OK"
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true; sleep 9
adb shell input tap $(at "^Аналітика$"); sleep 3
adb shell input tap $(seek "^Бюджет$"); sleep 3
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open settings; sleep 7; shot settings-1
for i in 2 3 4; do adb shell input swipe 160 500 160 140 500; sleep 2; shot settings-$i; done
adb shell am start -W -n $ACT --es open drive; sleep 4; shot drive
adb shell input tap $(at "^Увійти через Google$"); sleep 6; shot drive-account
timeout 20 adb shell pidof $PKG || { echo "DRIVE CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true; sleep 9
adb shell input tap $(at "^Аналітика$"); sleep 3
adb shell input tap $(seek "^Бюджет$"); sleep 3
# The same page after turning the phone, then every design on its side.
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 5; shot wide-budget
at "^(лишилось|перевищено на)$" || { echo "BUDGET LOST ON ROTATION"; exit 1; }
adb shell input tap $(at "^Календар$"); sleep 2; shot wide-calendar
adb shell input tap $(at "^Фінанси$"); sleep 3; shot wide-operations
adb shell input tap $(at "^Rozetka$|^Сільпо$"); sleep 3; shot wide-op; adb shell input keyevent 4; sleep 2
adb shell input tap $(at "^Налаштування$"); sleep 3; shot wide-settings
for look in "wide-card premium dark" "wide-light premium light" "wide-classic classic light" "wide-bento bento light" "wide-glass glass light"; do
  set -- $look
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $2 --es theme $3 --ez token true
  sleep 9; shot $1
  timeout 20 adb shell pidof $PKG || { echo "WIDE CRASHED: $1"; adb logcat -b crash -d | tail -80; exit 1; }
done
adb shell input tap $(at "^Аналітика$"); sleep 3; shot wide-glass-analytics
adb shell input tap $(at "^Бюджет$"); sleep 2; shot wide-glass-budget
# The same with the screen of a real phone, 890x400 dp.
adb shell wm size 400x890; adb shell wm density 160
for look in "phone-card premium dark" "phone-glass glass light"; do
  set -- $look
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $2 --es theme $3 --ez token true
  sleep 9; shot $1
  adb shell input tap $(at "^Аналітика$"); sleep 3
  adb shell input tap $(at "^Бюджет$"); sleep 2; shot $1-budget
  adb shell input tap $(at "^Фінанси$"); sleep 3; shot $1-operations
  [ $2 != premium ] || { adb shell input tap $(at "^Картка$"); sleep 3; shot $1-cards; at "^Усі картки$" || { echo "NO CARD MENU"; exit 1; }; adb shell input keyevent BACK; sleep 1; }
  timeout 20 adb shell pidof $PKG || { echo "WIDE CRASHED: $1"; adb logcat -b crash -d | tail -80; exit 1; }
done
adb shell wm size reset; adb shell wm density reset
adb shell settings put system user_rotation 0; sleep 3
adb shell cmd locale set-app-locales $PKG --user 0 --locales uk-UA
# The chosen size reaches the pages and survives turning the phone.
tab() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml $OUT/ui.xml >/dev/null; python3 -c 'import re,sys; b=re.search(r"text=\"Monobank\"[^>]*bounds=\"\[(\d+),\d+\]\[(\d+),", open(sys.argv[1]).read()); print(int(b[2])-int(b[1]) if b else 0)' $OUT/ui.xml; }
for n in 100 120; do
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es theme light --ez token true --ei scale $n; sleep 9; shot scale-$n
  eval "W$n=$(tab)"
done
adb shell settings put system user_rotation 1; sleep 4; shot scale-turned; adb shell settings put system user_rotation 0; sleep 4; TURNED=$(tab)
echo "scale: $W100 $W120 $TURNED"
[ $W100 -gt 0 ] && [ $((W120 * 100)) -gt $((W100 * 110)) ] && [ $TURNED = $W120 ] || { echo "SCALE LOST"; exit 1; }
echo "SCALE OK"
echo "WIDE OK"
exit 0
fi
adb shell cmd locale set-app-locales $PKG --user 0 --locales en-US
# Minified build against a fake AI server: SDK reflection has to survive R8.
python3 .github/scripts/fake-ai.py > $OUT/fake-ai.txt 2>&1 &
FAKE=$!
PKG=ua.monosync.app.smoke
ACT=$PKG/ua.monosync.ui.MainActivity
adb install -r -g app/build/outputs/apk/smoke/app-smoke.apk || exit 1
adb reverse tcp:8791 tcp:8791
adb shell am force-stop ua.monosync.app.debug
run ai
# Sent to the running activity: a fresh install may recreate it and lose the first intent.
adb shell am start -W -n $ACT --es monosync.ai test
sleep 12
adb exec-out screencap -p > $OUT/ai-chat.png
{ set +x; } 2>/dev/null
echo "PNGB64-BEGIN ai-chat"; gzip -c $OUT/ai-chat.png | base64 -w0; echo; echo "PNGB64-END ai-chat"
set -x
adb logcat -b crash -d | tail -60
adb shell uiautomator dump /sdcard/ai.xml && adb pull /sdcard/ai.xml $OUT/ai.xml
adb shell input tap $(at "^Записати каву$"); sleep 4; shot ai-form
adb shell uiautomator dump /sdcard/form.xml >/dev/null; adb shell cat /sdcard/form.xml | grep -q 'text="85' || { echo "CHAT BUTTON FAILED"; exit 1; }
adb shell input keyevent BACK; sleep 2
adb shell am start -W -n $ACT --es monosync.ai "купив\\ каву\\ за\\ 100"
sleep 8; shot ai-plan
adb shell input tap $(at "^(Так, все ок|Yes, all good)$"); sleep 3; shot ai-done
at "^(Відмінити|Undo)$" || { echo "CHAT COMMAND FAILED"; exit 1; }
adb shell input tap $(at "^(Список чатів|Chat list)$"); sleep 2; shot ai-chats
adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 2
adb shell input tap $(at "^(Фінанси|Finances)$"); sleep 3; shot ai-operation
at "^SMOKE-CAFE$" || { echo "CHAT OPERATION NOT SAVED"; exit 1; }
adb shell am start -W -n $ACT --es monosync.ai "покажи\\ врепт"
sleep 9; shot ai-wrapped
at "Дивитись|Watch" || { echo "CHAT WRAPPED MISSING"; exit 1; }
adb shell input tap $(at "Дивитись|Watch"); sleep 9; shot ai-wrapped-open
timeout 20 adb shell pidof $PKG || { echo "CHAT WRAPPED CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
adb shell input keyevent BACK; sleep 2
adb shell am start -W -n $ACT --es monosync.ai receipt
sleep 12
adb exec-out screencap -p > $OUT/receipt.png
{ set +x; } 2>/dev/null
echo "PNGB64-BEGIN receipt"; gzip -c $OUT/receipt.png | base64 -w0; echo; echo "PNGB64-END receipt"
set -x
adb logcat -b crash -d | tail -60
adb shell uiautomator dump /sdcard/receipt.xml && adb pull /sdcard/receipt.xml $OUT/receipt.xml
kill $FAKE
cat $OUT/fake-ai.txt
grep -q SMOKE-OK $OUT/ai.xml || { echo "AI SMOKE FAILED"; exit 1; }
grep -q SMOKE-SHOP $OUT/receipt.xml || { echo "RECEIPT SMOKE FAILED"; exit 1; }
adb shell input tap $(at "^(Open receipt|Відкрити чек)$"); sleep 3; shot receipt-big
at "^(Remove receipt|Прибрати чек)$" || { echo "RECEIPT DID NOT OPEN"; exit 1; }
# Two photos of one receipt share a line: it is counted once.
[ "$(grep -o 'text="Мило"' $OUT/ui.xml | wc -l)" = 1 ] || { echo "SEAM OF RECEIPT PHOTOS COUNTED TWICE"; exit 1; }
adb shell input tap $(at "^(Download receipt|Завантажити чек)$"); sleep 3; shot receipt-saved
adb logcat -d -s monosync | grep -q "PICTURE SAVED" || { echo "RECEIPT PICTURE NOT SAVED"; adb logcat -d -s monosync | tail; exit 1; }
adb pull "$(adb shell ls -t /sdcard/Pictures/monosync/*.png | head -1 | tr -d '\r')" $OUT/saved.png && { set +x; echo "PNGB64-BEGIN receipt-file"; gzip -c $OUT/saved.png | base64 -w0; echo; echo "PNGB64-END receipt-file"; set -x; }
adb shell input swipe 280 300 40 300 200; sleep 2; shot receipt-photo
at "^(Receipt photo|Фото чека)$" || { echo "RECEIPT PHOTO MISSING"; exit 1; }
adb shell input swipe 280 300 40 300 200; sleep 2; shot receipt-photo-2
at "^(Receipt photo|Фото чека)$" || { echo "SECOND RECEIPT PHOTO MISSING"; exit 1; }
echo "AI SMOKE PASSED"
# The model inside the phone: a tiny one is downloaded, checked and asked.
adb shell am force-stop $PKG; adb shell am start -W -n $ACT --es open ai; sleep 6; shot device-pick
if p=$(seek "GPT, Gemini"); then adb shell input tap $p; sleep 2; fi
adb shell input tap $(seek "^(AI on the phone|ШІ на телефоні)$" || echo 1 1); sleep 3; shot device-offer
adb shell input tap $(seek "^(Download, |Завантажити, )" || echo 1 1); sleep 2
p=$(at "^(Download now|Завантажити зараз)$") && adb shell input tap $p; sleep 4; shot device-loading
for i in $(seq 24); do sleep 10; at "^(Runs on|Працює на)" && break; done
shot device-ready; adb logcat -d | grep -E "monosync|litert|FATAL|WM-Worker" | tail -40
seek "^(Runs on|Працює на)" || { echo "DEVICE AI FAILED"; exit 1; }
adb logcat -d | grep "self test on CPU" || { echo "DEVICE AI SILENT"; exit 1; }
echo "DEVICE AI PASSED"
# The same through the sensor, swinging both ways.
adb shell settings put global animator_duration_scale 1
adb shell am force-stop ua.monosync.app.debug
timeout 90 adb shell am start -W -n ua.monosync.app.debug/ua.monosync.DemoActivity --es style premium --es theme dark --ez token true
sleep 8
for n in 1 2 3; do for g in 1:7:7 3:7:6 4:8:4 2:9:3 0:7:7 -2:6:8 -4:5:8 -3:7:6 0:7:7 4:7:6; do timeout 20 adb emu sensor set acceleration $g; sleep 0.7; done; done; sleep 1
timeout 20 adb shell pidof ua.monosync.app.debug || { echo "SENSOR LEAN FAILED"; timeout 20 adb logcat -b crash -d | tail -80; exit 1; }
shot lean-sensor
echo "SENSOR OK"
exit 0
