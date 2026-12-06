"""Smoke checks and unedited app screenshots. Only runs on the dedicated emulator."""
import io
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ADB = str(Path(os.environ['LOCALAPPDATA']) / 'Android/Sdk/platform-tools/adb.exe')
OUT = ROOT / 'rustore/screenshots'
OUT.mkdir(parents=True, exist_ok=True)
def adb(*args):
    return subprocess.check_output([ADB, '-s', 'emulator-5580', *args], timeout=25)
assert adb('shell', 'getprop', 'ro.kernel.qemu').strip() == b'1'
def tree():
    for attempt in range(5):
        try:
            adb('shell', 'rm', '-f', '/sdcard/cashback-qa.xml')
            adb('shell', 'uiautomator', 'dump', '--compressed', '/sdcard/cashback-qa.xml')
            return ET.fromstring(adb('shell', 'cat', '/sdcard/cashback-qa.xml').decode('utf-8'))
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ET.ParseError):
            subprocess.run([ADB, '-s', 'emulator-5580', 'shell', 'pkill', 'uiautomator'], timeout=5)
            time.sleep(1)
    raise AssertionError('Cannot read emulator UI')
def texts():
    return '\n'.join(n.get('text', '') for n in tree().iter('node'))
def click(label, index=0):
    for attempt in range(8):
        nodes = [n for n in tree().iter('node') if n.get('text', '').casefold() == label.casefold()]
        if len(nodes) > index:
            x1,y1,x2,y2 = map(int, re.findall(r'\d+', nodes[index].get('bounds')))
            adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))
            time.sleep(.5)
            return
        adb('shell', 'input', 'swipe', '540', '1900', '540', '650', '250')
    raise AssertionError('Button missing: ' + label)
def shot(name):
    # Exclude system status and navigation bars. App pixels otherwise remain unchanged.
    image = Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p')))
    image.crop((0, 136, image.width, image.height-66)).save(OUT / name)
    print('Captured: ' + name, flush=True)
def back():
    adb('shell', 'input', 'keyevent', '4'); time.sleep(.5)

adb('shell', 'am', 'force-stop', 'ru.esi.cashback.free')
adb('shell', 'am', 'start', '-n', 'ru.esi.cashback.free/ru.local.lentacashback.MainActivity')
time.sleep(1)
assert 'esi.company@yandex.ru' in texts()
shot('01-main.png')
for i, store in enumerate(['Лента', 'Магнит', 'Пятёрочка']):
    click('Открыть', i)
    overview = texts()
    assert 'Сохранено чеков:' in overview or 'Сохранено операций:' in overview
    back()
click('Посмотреть демонстрацию')
assert 'Вымышленные чеки' in texts()
shot('02-demo-lenta.png')
click('Магнит'); assert 'Демонстрация · Магнит' in texts()
shot('03-demo-magnit.png')
click('Пятёрочка'); assert 'Демонстрация · Пятёрочка' in texts()
shot('04-demo-pyaterochka.png')
click('Проверить и подтвердить выбор')
assert 'подтвердить выбор' in texts().casefold()
shot('05-confirmation.png')
click('Отмена')
click('Проверить и подтвердить выбор')
click('Подтвердить выбор')
assert 'Демонстрационный выбор подтверждён' in texts()
click('Показать смену месяца')
assert 'Требуется новое подтверждение' in texts()
shot('06-month-change.png')
for attempt in range(6):
    date_nodes = [n for n in tree().iter('node') if n.get('text', '').startswith('По ') and n.get('class') == 'android.widget.Button']
    if date_nodes:
        click(date_nodes[0].get('text')); break
    adb('shell', 'input', 'swipe', '540', '1900', '540', '800', '250')
else:
    raise AssertionError('Report date button missing')
positive = next(n for n in tree().iter('node') if n.get('resource-id') == 'android:id/button1')
click(positive.get('text'))
sealed = adb('shell', 'cat', '/data/user/0/ru.esi.cashback.free/shared_prefs/secure_demo_report.xml').decode('utf-8')
assert 'v1:' in sealed and '2026-' not in sealed
adb('shell', 'input', 'swipe', '540', '1850', '540', '600', '400')
shot('08-report.png')
adb('shell', 'am', 'force-stop', 'ru.esi.cashback.free')
adb('shell', 'am', 'start', '-n', 'ru.esi.cashback.free/ru.local.lentacashback.MainActivity')
time.sleep(1)
click('Посмотреть демонстрацию')
assert 'Демонстрация' in texts() and 'Защищённые данные недоступны' not in texts()
print('PASS: report values encrypted on disk and readable after process restart.', flush=True)
back()
click('Данные и конфиденциальность')
assert 'esi.company@yandex.ru' in texts()
adb('shell', 'input', 'swipe', '540', '450', '540', '1950', '350')
shot('07-privacy.png')
click('Удалить все локальные данные и выйти')
assert 'Удалить данные с этого устройства?' in texts()
click('Отмена')
click('Удалить все локальные данные и выйти')
click('Удалить данные')
assert 'Категории кешбэка' in texts()
assert adb('shell', 'sh', '-c', "'test ! -e /data/user/0/ru.esi.cashback.free/shared_prefs/secure_demo_report.xml && echo deleted'").strip() == b'deleted'
print('PASS: three stores, demo tabs, cancellation, confirmation, month reset, privacy, deletion and return to main.')
