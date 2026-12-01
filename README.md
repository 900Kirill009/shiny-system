# CU Дедлайны — виджеты для домашнего экрана Android

Показывает дедлайны и статусы работ из LMS Central University и напоминает
за сутки и за три часа до дедлайна. Всё работает на телефоне: ни сервера
посередине, ни отправки данных куда-либо нет.

## Что показывает

- **Дедлайны** (4×2): сначала просроченное, дальше ближайшее по времени. В строке — работа, предмет, сколько осталось и статус.
- **Статусы** (2×2): сколько работ не начато, в работе, просрочено, на проверке, плюс ближайший дедлайн.
- **Напоминания**: за сутки и за три часа до дедлайна. Уведомлений об оценках нет.

## Вход

Два способа, оба в одном экране приложения:

1. **Страница входа** — приложение открывает обычную страницу CU, вы входите как в браузере и нажимаете «Готово».
2. **Вставить cookie вручную** — для тестов удобнее: копируете заголовок `Cookie` из браузера на компьютере (F12 → Network → любой запрос к `my.centraluniversity.ru` → заголовок `Cookie`) и вставляете строкой.

Перед сохранением приложение проверяет cookie живым запросом к
`GET /micro-lms/students/me`. Cookie лежит в `EncryptedSharedPreferences`
(ключ в Android Keystore) и никогда не попадает в логи.

## Сборка

```bash
# нужен JDK 17+ и Android SDK с platform 35 и build-tools 35
ANDROID_HOME=/opt/android-sdk ./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Проверки:

```bash
./gradlew :app:testDebugUnitTest     # 30+ тестов на JVM
python3 scripts/inventory.py         # обновить docs/endpoints.md из спеки
```

Установка на телефон: `adb install -r app/build/outputs/apk/debug/app-debug.apk`,
затем долгое нажатие на домашнем экране → Виджеты → «CU Дедлайны».

## Что важно знать про данные

- Дедлайны берутся из `GET /micro-lms/courses/{id}/overview` — один запрос на курс.
- Статус задачи в API есть только по одной задаче: `GET /micro-lms/tasks/{taskId}`.
  `taskId` лежит в материалах лонгрида, поэтому статусы докачиваются в фоне
  порциями: работы в окне ±21 день, не больше 30 задач за обновление,
  начиная с ближайших. Остальным остаётся статус из прошлого снимка.
- Уведомлений и push в API нет — напоминания строятся на телефоне из
  уже скачанных данных. Android не даёт фоновому обновлению работать чаще
  раза в 15 минут, поэтому напоминание может прийти с задержкой до 15 минут.
- Кэш — один файл `snapshot.json` в приватной папке приложения, TTL 15 минут.
  Виджет всегда показывает время снимка, чтобы не выглядеть свежее, чем он есть.

## Структура

```
spec/            зафиксированная копия OpenAPI LMS + SOURCE.md (commit, sha256)
scripts/         inventory.py — инвентарь эндпоинтов → docs/endpoints.md
docs/            endpoints.md (сгенерирован)
preview/         widget.html — макет виджетов для браузера
app/src/main/java/ru/cu/deadlines/
  model/         разбор ответов, снимок, вся логика отображения (без Android)
  net/           Http (только GET), LmsClient, проверка cookie
  storage/       SessionStore (EncryptedSharedPreferences), CacheStore
  data/          SnapshotRepository — сборка снимка с бюджетом запросов
  widget/        RemoteViews-рендер и AppWidgetProvider'ы
  work/          WorkManager: 15 минут + ручное обновление
  notify/        ReminderLogic (чистая логика) + Notifications
  ui/            SetupActivity: страница входа или ручная cookie
app/src/test/    JVM-тесты, включая контракт со спекой
```
