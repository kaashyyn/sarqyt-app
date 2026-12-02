# Просроченные заказы — 29 ноября 2026

Оплаченные заказы со статусом `ACTIVE` после `listings.pickup_to` автоматически
переходят в `NO_SHOW`. Записывается время закрытия, история, цены, платежи и
остатки боксов сохраняются. Снятие позиции с публикации не мешает закрытию.

На production включён `sarqyt-order-expiry.timer`: каждую минуту он запускает
`sarqyt-order-expiry.service` с SQL из
`/opt/sarqyt/deploy/expire-uncollected-orders.sql`. Сервер приложения не
пересобирался и не перезапускался. Пять накопившихся заказов закрыты; исходные
строки сохранены в закрытом каталоге
`/home/ubuntu/order-expiry-backup-20261129/orders-before.jsonl`.

Исходный код API также закрывает просроченные заказы фоновым обработчиком и
перед ответом на запрос списка заказов партнёра. После выкладки этой версии
API таймер можно отключить: `sudo systemctl disable --now sarqyt-order-expiry.timer`.
Параллельная работа безопасна: оба обработчика меняют только `ACTIVE`.

Проверка: `systemctl list-timers sarqyt-order-expiry.timer` и
`sudo journalctl -u sarqyt-order-expiry.service --since today`.
Повторный проход при отсутствии новых просроченных заказов должен давать
`UPDATE 0`. SQL использует UTC независимо от часового пояса PostgreSQL.
