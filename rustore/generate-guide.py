"""Generate the public, searchable guide from the offline Android resource."""
from pathlib import Path
import html

root = Path(__file__).resolve().parents[1]
source = (root / 'res/raw/user_guide.txt').read_text(encoding='utf-8')
source = (source.replace("Магните и Пятёрочке", "Магните, Перекрёстке и Пятёрочке")
          .replace("Во всех четырёх разделах", "Во всех пяти разделах")
          .replace("Для Ашана, Магнита и Пятёрочки используйте кнопку «Войти», для Ленты — «Войти в Ленту».", "В нужном магазине нажмите «Войти».")
          .replace("«Проверить и подтвердить выбор»","«Установить категории кэшбэка»")
          .replace("«Обновить только категории»","«Обновить категории кэшбэка из магазина»"))
source += "\n\nВ версии 1.4.28 откройте «Ваши покупки за период» для просмотра чеков. Для напоминаний включите «Напоминать 1-го числа» и разрешите уведомления. Кнопка «Проверить уведомление» отправит пробное напоминание. Нажмите на него, чтобы перейти к списку магазинов.\n"
sections = source.split('\n## ')[1:]
page = '''<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Инструкция — Кэшбэк - умный выбор</title>
<style>body{max-width:900px;margin:32px auto;padding:0 20px;background:#f6f8fc;color:#172c48;font:18px/1.65 system-ui}h1{line-height:1.2}a{color:#0757b8}input,button{font:inherit;padding:10px;box-sizing:border-box}input{width:100%;margin:12px 0}details{background:white;border:1px solid #d8e1ef;border-radius:12px;margin:12px 0;padding:15px}summary{cursor:pointer;font-weight:650}pre{white-space:pre-wrap;overflow-wrap:anywhere;font:inherit}nav{display:flex;flex-direction:column}button{margin-right:8px} :focus-visible{outline:3px solid #0757b8}</style>
<main><h1>Кэшбэк - умный выбор</h1><p>Подробная инструкция бесплатной версии с магазинами. Редакция 27 декабря 2026 года. В приложении это руководство работает без интернета.</p>
<label for="search">Поиск по инструкции</label><input id="search" type="search" placeholder="Например: вход, чеки, категории"><button id="expand">Раскрыть все</button><button id="collapse">Свернуть все</button><p id="count" aria-live="polite"></p><nav aria-label="Оглавление">'''
for i, section in enumerate(sections, 1):
    title, body = section.split('\n', 1)
    page += f'<a href="#section-{i}">{html.escape(title.strip())}</a>'
page += '</nav>'
for i, section in enumerate(sections, 1):
    title, body = section.split('\n', 1)
    page += f'<details id="section-{i}"><summary>{html.escape(title.strip())}</summary><pre>{html.escape(body.strip())}</pre></details>'
page += '''<p>Поддержка: <a href="mailto:esi.company@yandex.ru">esi.company@yandex.ru</a> · <a href="privacy.html">Политика конфиденциальности</a></p></main>
<script>const sections=[...document.querySelectorAll('details')],search=document.querySelector('#search'),count=document.querySelector('#count');const norm=s=>s.toLocaleLowerCase('ru').replaceAll('ё','е');function filter(){const q=norm(search.value.trim());let n=0;sections.forEach(s=>{s.hidden=q&&!norm(s.textContent).includes(q);if(!s.hidden)n++;if(q&&!s.hidden)s.open=true});count.textContent=n?'Разделов: '+n+' из '+sections.length:'Ничего не найдено. Попробуйте другое слово.'}search.addEventListener('input',filter);document.querySelector('#expand').onclick=()=>sections.forEach(s=>s.open=true);document.querySelector('#collapse').onclick=()=>sections.forEach(s=>s.open=false);function hash(){const el=document.getElementById(location.hash.slice(1));if(el&&el.tagName==='DETAILS'){search.value='';filter();el.open=true;el.scrollIntoView()}}addEventListener('hashchange',hash);filter();hash();</script></html>'''
(root / 'rustore/help.html').write_text(page, encoding='utf-8')
(root / 'rustore/USER-GUIDE.txt').write_text(source, encoding='utf-8')
assert len(sections) == 20
print(f'Generated 20 sections; full guide {len(source)} characters')
