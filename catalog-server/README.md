# Сбор неизвестных товаров

Python 3.14 и Waitress 3.0.2. Установите requirements.txt и запустите `python server.py serve --data ./data`. Сервер слушает 127.0.0.1:8765; публичное подключение приложения требует HTTPS reverse proxy.

POST /v1/unknown-products принимает chain, consent_version=1 и products с name, необязательными product_id/barcode. Сети хранятся отдельно: auchan, lenta, magnit, perekrestok, pyaterochka. Поля аккаунта и полного чека отклоняются. Публичного чтения нет; GET /health проверяет доступность.

`python server.py backup --data ./data` сохраняет до 14 копий SQLite. `python server.py export --data ./data` создаёт пять CSV в exports. Резервные копии следует переносить на отдельный носитель. Наблюдения имеют статус unverified; автоматическое присвоение товарной категории отсутствует.

Проверки: `python -W error::ResourceWarning -m unittest -v test_server test_http`. Тесты работают с временными БД.
