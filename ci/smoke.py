"""Run against the installed, minified APK on the Actions Android emulator."""
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

APP = 'io.github.cute_rui.qrapp'
TILE = APP + '/app.qrapp.ScanTile'
DIR = Path('evidence')

def shell(*args):
    return subprocess.check_output(['adb', 'shell', *map(str, args)], text=True).strip()

def save(name):
    (DIR / (name + '.png')).write_bytes(subprocess.check_output(['adb', 'exec-out', 'screencap', '-p']))

def wait(label, tap=False, timeout=30):
    until = time.monotonic() + timeout
    while time.monotonic() < until:
        xml = shell('uiautomator', 'dump', '/sdcard/ui.xml')
        if 'dumped' not in xml:
            time.sleep(1)
            continue
        dump = shell('cat', '/sdcard/ui.xml')
        (DIR / 'last.xml').write_text(dump)
        for node in ET.fromstring(dump).iter('node'):
            if label in (node.get('text'), node.get('content-desc')):
                if tap:
                    if node.get('enabled') != 'true':
                        continue
                    x, y, xx, yy = map(int, re.findall(r'\d+', node.get('bounds')))
                    shell('input', 'tap', (x + xx) // 2, (y + yy) // 2)
                print('OK', label, flush=True)
                return
        time.sleep(.5)
    raise AssertionError('Missing ' + label + ' on screen')

def test():
    supports_prompt = int(shell('getprop', 'ro.build.version.sdk')) >= 33
    print(shell('am', 'start', '-W', '-n', APP + '/app.qrapp.MainActivity'))
    wait('暂停扫码')
    time.sleep(4)
    save('scan')
    wait('暂停扫码', True)
    wait('扫描已暂停')
    wait('继续扫码', True)
    wait('设置', True)
    wait('添加「扫一扫」快捷开关', supports_prompt)
    if supports_prompt:
        wait('Add tile')
        save('system-confirm')
        wait('Add tile', True)
        time.sleep(2)
        assert 'ScanTile' in shell('settings', 'get', 'secure', 'sysui_qs_tiles')
        print('SystemUI accepted the in-app tile request', flush=True)
    wait('返回', True)
    wait('翻译', True)
    wait('拍照')
    time.sleep(4)
    wait('拍照', True)
    wait('拍照翻译')
    save('translation')
    wait('配置视觉模型')
    wait('返回', True)
    wait('问答', True)
    wait('拍照')
    time.sleep(4)
    wait('拍照', True)
    wait('看图问答')
    save('ask')

    # Switch away from photo review using the actual SystemUI tile.
    shell('input', 'keyevent', 'HOME')
    if not supports_prompt:
        print(shell('cmd', 'statusbar', 'add-tile', TILE))
    shell('cmd', 'statusbar', 'expand-settings')
    time.sleep(4)
    print('Quick Settings:', shell('settings', 'get', 'secure', 'sysui_qs_tiles'))
    assert 'ScanTile' in shell('settings', 'get', 'secure', 'sysui_qs_tiles')
    print(shell('cmd', 'statusbar', 'click-tile', TILE))
    time.sleep(3)
    wait('暂停扫码')
    save('after-tile')
    print('SystemUI tile returned to live scanning')
    memory = shell('dumpsys', 'meminfo', APP)
    (DIR / 'meminfo.txt').write_text(memory)
    print('\n'.join(line for line in memory.splitlines() if 'TOTAL' in line))

try:
    test()
except Exception:
    save('failure')
    print(shell('dumpsys', 'activity', 'activities')[:1600])
    raise
