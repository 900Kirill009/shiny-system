# Источник спеки

| Поле | Значение |
|---|---|
| Файл | `lmsapi.re.openapi.yaml` |
| Upstream | https://raw.githubusercontent.com/cu-devs-collective/open-cu-services-openapi/master/spec/lmsapi/lmsapi.re.openapi.yaml |
| Репозиторий | https://github.com/cu-devs-collective/open-cu-services-openapi |
| Commit (последний, менявший файл) | `081bf92f4d904901fd6b83dec53248747f2d70a8` |
| Дата коммита | 2026-05-01T15:38:35Z |
| Сообщение коммита | `chore(release): spec lmsapi v0.1.0` |
| Версия спеки | `0.1.0` (`x-re.releaseDate: 2026-05-01`) |
| Сервер | https://my.centraluniversity.ru/api |
| SHA-256 файла | `f61b962cfae9dce7135cf9c1fbcbd75a9b79d5dc160f1948c622eb5f23d6d34f` |
| Скачано | 2026-11-30 |

Обновление спеки: скачать файл по URL выше, сверить версию, обновить таблицу,
перегенерировать `docs/endpoints.md` (`python3 cu-widget/scripts/inventory.py`)
и прогнать `./gradlew test` — тест `SpecContractTest` проверит, что все поля и
пути, которые читает приложение, по-прежнему есть в спеке.

Проверено вручную: `GET https://my.centraluniversity.ru/api/micro-lms/students/me`
без cookie отвечает `401 {"title":"Unauthorized","status":401,"traceId":...}`,
то есть живой сервер соответствует спеке и требует cookie-сессию.
