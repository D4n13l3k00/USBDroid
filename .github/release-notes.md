# USBDroid 1.4.0

## Русский

### Активность USB

- Индикаторы показывают, когда компьютер читает данные с телефона или записывает их. Зелёный — чтение, оранжевый — запись.
- Для каждого направления видны текущая скорость, объём данных за сеанс и график за последние 30 секунд.
- Для образов статистика доступна, если ядро телефона предоставляет счётчики чтения и записи. Для папок по MTP учитываются только данные файлов, без служебного трафика.

### Исправления USB

- В режиме совместимости образы теперь подключаются и на прошивках, где Android не сообщает текущий режим USB через системные свойства. USBDroid определяет активные функции по ConfigFS и восстанавливает их после извлечения образа.
- Ошибка подготовки USB больше не приводит к повторному запросу уже выданного root-доступа. Если создать отдельное USB-устройство не удалось, приложение ищет доступные системные накопители. Причину ошибки можно увидеть в настройках USB и диагностике.
- Если не удалось проверить, подключён ли образ, приложение блокирует его изменение и удаление до успешной проверки.

## English

### USB activity

- Indicators show when the computer reads from the phone (green) or writes to it (orange).
- Each direction shows the current speed, total data transferred during the session, and a 30-second graph.
- Disk image statistics require kernel I/O counters. For folders shared over MTP, the app counts file data only, excluding protocol traffic.

### USB fixes

- Compatibility mode can now connect images when Android leaves the USB mode properties empty. USBDroid reads the active functions from ConfigFS and restores them on eject.
- USB setup errors no longer prompt you to grant root access again. If USBDroid cannot create a separate USB gadget, it looks for existing storage devices. USB settings and diagnostics show the cause of the error.
- If the app cannot determine whether an image is connected, it blocks edits and deletion until the check succeeds.
