#!/usr/bin/env python3
"""仮想 Pixel でタスクタイマーを開始から非常口まで通す。使い方は同じフォルダの SKILL.md。

  python3 .claude/skills/verify/drive.py               仮想機を3台立て、下の3つを同時に通して止める
  python3 .claude/skills/verify/drive.py start         開始 → 1分待つ → 時間切れ → 覆い
  python3 .claude/skills/verify/drive.py switch        延長 → 終了 → 評価 → 次のタスク
  python3 .claude/skills/verify/drive.py exit          非常口
  python3 .claude/skills/verify/drive.py start --keep   止めずに残す（続けて手で触るとき。もう一度流すと使い回す）

本物の Pixel には触らない（adb は必ず下の SERIAL だけに送る）。仮想機は -read-only で立てるので、何をしても元の状態に戻る。
"""
import re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SDK = Path.home() / 'Library/Android/sdk'
PORTS = {'start': '5580', 'switch': '5582', 'exit': '5584'}
PART = next((a for a in sys.argv[1:] if a in PORTS), None)
PORT = PORTS.get(PART)
AVD, PKG = 'Pixel_9a', 'com.aki.tasktimer'
SERIAL = f'emulator-{PORT}'
OUT = ROOT / 'build/verify' / (PART or '')
APK = ROOT / 'app/build/outputs/apk/debug/app-debug.apk'


def adb(*args, check=True):
    r = subprocess.run([SDK / 'platform-tools/adb', '-s', SERIAL, *args], capture_output=True, text=True, timeout=60)
    if check and r.returncode:
        raise RuntimeError(f'adb {args}: {r.stdout}{r.stderr}')
    return r.stdout.strip()


def sh(cmd, check=True):
    return adb('shell', cmd, check=check)


def until(what, fn, sec=10):
    end = time.time() + sec
    while time.time() < end:
        v = fn()
        if v:
            return v
        time.sleep(0.4)
    shot('NG')
    raise AssertionError(f'{what}（{sec}秒待っても、ならない）。画面: {[t for t, _ in nodes() if t]}')


def nodes():
    """画面に出ている (文字, 中心の座標)。入力欄は 'EditText' でも引ける。"""
    if 'dumped' not in sh('uiautomator dump /sdcard/u.xml', check=False):
        return []
    out = []
    for n in ET.fromstring(sh('cat /sdcard/u.xml')).iter('node'):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        at = ((x1 + x2) // 2, (y1 + y2) // 2)
        out.append((n.get('text') or n.get('content-desc'), at))
        if n.get('class') == 'android.widget.EditText':
            out.append(('EditText', at))
    return out


def find(text, nth=0):
    hit = [at for t, at in nodes() if t == text or (text.endswith('…') and t.startswith(text[:-1]))]
    return hit[nth] if len(hit) > (nth if nth >= 0 else 0) else None


def see(text, sec=10):
    return until(f'「{text}」が出る', lambda: find(text), sec)


def tap(text, nth=0, sec=10):
    x, y = until(f'「{text}」が出る', lambda: find(text, nth), sec)
    sh(f'input tap {x} {y}')


def fill(text, nth=0):
    tap('EditText', nth)
    time.sleep(0.5)
    sh(f'input text {text}')


def shot(name):
    with open(OUT / f'{name}.png', 'wb') as f:
        subprocess.run([SDK / 'platform-tools/adb', '-s', SERIAL, 'exec-out', 'screencap', '-p'], stdout=f, timeout=30)


def vibrating():
    now = sh('dumpsys vibrator_manager').split('CurrentVibration:')[1].split('CurrentExternalVibration:')[0]
    return PKG in now


def home():
    sh('input keyevent KEYCODE_HOME')


def skip_to_deadline():
    """仮想機の時計だけを1分進めて、期限を今すぐ迎えさせる。"""
    sh(f'date @{int(sh("date +%s")) + 60}')


def hold_exit(sec):
    """右上の角を sec 秒押し続ける。"""
    w = int(sh('wm size').split()[-1].split('x')[0])
    sh(f'input swipe {w - 90} 230 {w - 90} 230 {int(sec * 1000)}')


def start_task(name):
    """名前を決める画面から、予定1分で始める。"""
    fill(name)
    sh('input keyevent KEYCODE_ENTER')
    tap('Hobby')
    fill('1', -1)
    sh('input keyevent KEYCODE_BACK')  # キーボードを閉じる
    tap('開始する')
    see('いまのタスク')
    see(name)


def boot():
    if 'device' in adb('get-state', check=False):
        return
    subprocess.Popen([SDK / 'emulator/emulator', '-avd', AVD, '-port', PORT, '-no-window', '-no-audio', '-no-boot-anim',
                      '-no-snapshot', '-read-only', '-gpu', 'host'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    end = time.time() + 90
    while sh('getprop sys.boot_completed', check=False) != '1':
        assert time.time() < end, '90秒待っても仮想 Pixel が立ち上がらない'
        time.sleep(1)


def prepare():
    adb('root')
    time.sleep(1.5)
    adb('wait-for-device')
    for k in ('window_animation_scale', 'transition_animation_scale'):
        sh(f'settings put global {k} 0', check=False)

    def offline():  # 立ち上げ直後は受け付けないことがあるので、切れたと確かめられるまで繰り返す
        sh('cmd connectivity airplane-mode enable', check=False)
        return sh('settings get global airplane_mode_on', check=False) == '1'
    until('電波が切れる', offline, 30)
    adb('install', '-r', '-g', str(APK))
    sh(f'pm clear {PKG}')
    for p in ('POST_NOTIFICATIONS', 'CAMERA', 'READ_CALENDAR'):
        sh(f'pm grant {PKG} android.permission.{p}')
    sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow')
    sh(f'appops set {PKG} USE_FULL_SCREEN_INTENT allow')
    sh('input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard')
    assert sh(f'grep -lr notion_token_enc /data/data/{PKG}/files', check=False) == '', '合言葉が入っている'


t0 = time.time()


def step(m):
    print(f'  合格 {time.time() - t0:4.0f}秒  [{PART}] {m}', flush=True)


def first_task():
    sh(f'am start -W -n {PKG}/.MainActivity')
    see('計測していません', 20)
    time.sleep(1)  # 立ち上げ直後は、押しても効かないことがある
    tap('タスクを開始する')
    start_task('verify1')


def check_start():
    first_task()
    shot('1-開始')
    step('予定1分で始まる')

    home()
    see('予定時間を超過', 80)  # ここだけ時計を進めず、本当に1分待つ
    until('振動する', vibrating)
    shot('2-時間切れ')
    step('ほかの画面にいても、1分で時間切れの画面が出て振動する')

    home()
    see('── タップして戻る ──')
    shot('3-覆い')
    tap('── タップして戻る ──')
    see('予定時間を超過')
    step('ホームへ逃げると覆いが出て、押すと戻る')


def check_switch():
    first_task()
    skip_to_deadline()
    see('予定時間を超過', 20)
    until('振動する', vibrating)
    fill('1')
    tap('延長する…')
    until('振動が止まる', lambda: not vibrating())
    home()
    time.sleep(3)
    assert not find('── タップして戻る ──'), '延長したのに覆いが残る'
    step('延長すると振動が止まり、ホームに出られる')

    skip_to_deadline()
    see('予定時間を超過', 20)
    tap('タスクを終了する')
    until('振動が止まる', lambda: not vibrating())
    fill('ok')
    tap('次へ')
    see('タスク名')
    home()
    see('── タップして戻る ──')
    tap('── タップして戻る ──')
    see('タスク名')
    start_task('verify2')
    shot('4-次のタスク')
    home()
    time.sleep(3)
    assert not find('── タップして戻る ──'), '次を始めたのに覆いが残る'
    step('終了 → 評価 → 次のタスクで切り替わる。決めるまでは逃げられない')


def check_exit():
    first_task()
    skip_to_deadline()
    see('予定時間を超過', 20)
    hold_exit(5)
    time.sleep(1)
    assert not find('強制的に閉じますか？'), '5秒で非常口が開いた'
    hold_exit(31)
    see('強制的に閉じますか？')
    shot('非常口')
    tap('やめる')
    step('時間切れの画面の非常口：5秒では開かず、30秒で開く')

    home()
    time.sleep(3)
    see('予定時間を超過')
    home()
    see('── タップして戻る ──')
    step('ホームへ逃げると、1回目は自動で戻り、2回目からは覆いが残る')
    hold_exit(31)
    see('強制的に閉じますか？')
    tap('閉じる')
    until('振動が止まる', lambda: not vibrating())
    home()
    time.sleep(5)
    assert not find('── タップして戻る ──') and not find('予定時間を超過'), '非常口で閉じたのに、また出た'
    sh(f'am start -n {PKG}/.MainActivity')
    see('いまのタスク')
    see('verify1')
    step('覆いの非常口：30秒で閉じ、もう出ない。タスクは進行中のまま残る')


def run():
    prepare()
    step('外へ送れない（電波なし・合言葉なし）')
    {'start': check_start, 'switch': check_switch, 'exit': check_exit}[PART]()
    crash = sh(f"logcat -d -b crash | grep -A3 '{PKG}'", check=False)
    assert not crash, crash
    print(f'{PART} の確認：合格（{time.time() - t0:.0f}秒）。画面は {OUT}')


if __name__ == '__main__':
    assert APK.exists(), '先に assembleDebug でアプリを作る'
    if not PART:
        both = [subprocess.Popen([sys.executable, __file__, part, *sys.argv[1:]]) for part in PORTS]
        ng = sum(p.wait() != 0 for p in both)
        print('通しの確認：' + (f'不合格（{ng}つ）' if ng else '合格'))
        sys.exit(ng)
    OUT.mkdir(parents=True, exist_ok=True)
    boot()
    try:
        run()
    finally:
        if '--keep' not in sys.argv:
            adb('emu', 'kill', check=False)
            for _ in range(20):  # 消えきる前に次を流すと、消えかけの仮想機を使い回してしまう
                time.sleep(1)
                if 'device' not in adb('get-state', check=False):
                    break
