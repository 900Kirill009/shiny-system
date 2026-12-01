#!/usr/bin/env python3
"""Полный отчёт по дедлайнам CU LMS для терминала (Termux, Linux, macOS).

Cookie `bff.cookie` запрашивается скрытым вводом (getpass) и живёт только
в памяти процесса: ничего не пишется на диск, не попадает в историю команд
и не печатается обратно.

Запуск:
    python3 deadlines.py                    # окно ±14 дней, со статусами
    python3 deadlines.py --days 7           # окно ±7 дней
    python3 deadlines.py --no-status        # без запросов статусов (в 2-3 раза быстрее)
    python3 deadlines.py --json report.json # плюс машинный дамп в файл
    python3 deadlines.py --json -           # только JSON в stdout

Зависимостей нет — только стандартная библиотека.
"""
from __future__ import annotations

import argparse
import getpass
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import UTC, datetime, timedelta

BASE_URL = "https://my.centraluniversity.ru/api"
COOKIE_NAME = "bff.cookie"
USER_AGENT = "cu-deadlines-report/1.0 (personal use)"
COURSE_PAGE = 50
MATERIAL_PAGE = 100
MAX_COURSE_PAGES = 10
MAX_MATERIAL_PAGES = 10
MIN_COOKIE_LEN = 8
MAX_COOKIE_LEN = 4096
COOKIE_ALLOWED = re.compile(r"^[A-Za-z0-9._~+/=%\-]+$")

STATUS_LABELS = {
    "backlog": "не начато",
    "inProgress": "в работе",
    "submitted": "сдано",
    "review": "на проверке",
    "evaluated": "оценено",
    "failed": "не сдано",
}
HANDED_IN = {"submitted", "review", "evaluated"}


# --------------------------------------------------------------------------
# cookie


def extract_cookie(raw: str | None) -> str | None:
    """Достаёт значение bff.cookie из того, что вставил человек.

    Принимает и чистое значение, и «bff.cookie=...», и целый заголовок Cookie.
    """
    if not raw or not raw.strip():
        return None
    text = (
        raw.replace("\r\n", ";")
        .replace("\n", ";")
        .replace("\r", ";")
        .replace("Cookie:", "")
        .strip()
    )
    pairs = [p.strip() for p in text.split(";") if p.strip()]
    named = None
    for pair in pairs:
        name = pair.split("=", 1)[0].strip()
        if name.lower() == COOKIE_NAME:
            named = pair
            break
    if named is not None:
        value = named.split("=", 1)[1] if "=" in named else ""
    elif len(pairs) == 1:
        value = pairs[0]
    else:
        return None
    value = value.strip().strip("\"'").strip()
    if MIN_COOKIE_LEN <= len(value) <= MAX_COOKIE_LEN and COOKIE_ALLOWED.match(value):
        return value
    return None


# --------------------------------------------------------------------------
# сеть


class ApiError(Exception):
    def __init__(self, code: int, message: str):
        super().__init__(message)
        self.code = code


class NetworkError(ApiError):
    """Ответа нет вовсе: DNS, соединение, таймаут."""

    def __init__(self, message: str):
        super().__init__(0, message)


class SessionRejected(Exception):
    """Первый же запрос не прошёл: значение cookie не работает."""


class Api:
    """Только GET, только один домен, TLS проверяется."""

    def __init__(self, cookie: str, base: str | None = None, timeout: float = 20.0,
                 delay: float = 0.2, log=None):
        self._cookie = cookie
        self._base = (base or BASE_URL).rstrip("/")
        self._timeout = timeout
        self._delay = delay
        self.requests = 0
        self._log = log or (lambda _msg: None)
        self._last = 0.0

    def _throttle(self) -> None:
        wait = self._last + self._delay - time.monotonic()
        if wait > 0:
            time.sleep(wait)

    def get(self, path: str, **params) -> dict:
        url = self._base + path
        if params:
            url += "?" + urllib.parse.urlencode(params)
        request = urllib.request.Request(url, method="GET")
        request.add_header("Accept", "application/json")
        request.add_header("Cookie", f"{COOKIE_NAME}={self._cookie}")
        request.add_header("User-Agent", USER_AGENT)
        self._throttle()
        try:
            with urllib.request.urlopen(request, timeout=self._timeout) as response:
                body = response.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as exc:
            code = exc.code
            exc.close()
            raise ApiError(code, f"HTTP {code} на {path}") from None
        except urllib.error.URLError as exc:
            raise NetworkError(f"сеть недоступна: {exc.reason}") from None
        except TimeoutError:
            raise NetworkError(f"таймаут на {path}") from None
        finally:
            self.requests += 1
            self._last = time.monotonic()
        if not body.strip():
            raise ApiError(0, f"пустой ответ на {path}")
        try:
            parsed = json.loads(body)
        except json.JSONDecodeError:
            raise ApiError(0, f"не JSON на {path}") from None
        if not isinstance(parsed, dict):
            raise ApiError(0, f"неожиданный JSON на {path}")
        return parsed


# --------------------------------------------------------------------------
# разбор — те же поля, что разбирает приложение (LmsParse.kt)


def _id(obj: dict, key: str) -> str | None:
    value = obj.get(key)
    if value is None:
        return None
    text = str(value).strip()
    return text or None


def _instant(obj: dict, key: str) -> datetime | None:
    raw = obj.get(key)
    if raw is None:
        return None
    text = str(raw).strip()
    if not text:
        return None
    try:
        moment = datetime.fromisoformat(text)
    except ValueError:
        return None
    if moment.tzinfo is None:
        moment = moment.replace(tzinfo=UTC)
    return moment.astimezone(UTC)


def _number(obj: dict, key: str) -> float | None:
    value = obj.get(key)
    if value is None or isinstance(value, bool):
        return None
    if isinstance(value, (int, float)):
        return float(value)
    if isinstance(value, str):
        try:
            return float(value)
        except ValueError:
            return None
    return None


def _integer(obj: dict, key: str) -> int | None:
    value = _number(obj, key)
    return None if value is None else int(value)


def status_label(state: str | None) -> str:
    if not state:
        return "статус ?"
    return STATUS_LABELS.get(state, "статус ?")


def _total(body: dict) -> int | None:
    paging = body.get("paging")
    if isinstance(paging, dict) and isinstance(paging.get("totalCount"), int):
        return paging["totalCount"]
    return None


def _paged(fetch, page_size: int, max_pages: int) -> list[dict]:
    items: list[dict] = []
    offset = 0
    for _ in range(max_pages):
        body = fetch(limit=page_size, offset=offset)
        page = [x for x in (body.get("items") or []) if isinstance(x, dict)]
        items += page
        offset += len(page)
        total = _total(body)
        if not page:
            break
        if total is not None:
            if offset >= total:
                break
        elif len(page) < page_size:
            break
    return items


def parse_courses(body: dict) -> list[dict]:
    out = []
    for item in body.get("items") or []:
        if not isinstance(item, dict):
            continue
        course_id = _id(item, "id")
        if not course_id:
            continue
        out.append({
            "id": course_id,
            "name": (item.get("name") or "").strip() or "Курс",
            "archived": bool(item.get("isArchived", False)),
        })
    return out


def parse_exercises(body: dict, course: dict) -> list[dict]:
    out = []
    for theme in body.get("themes") or []:
        if not isinstance(theme, dict):
            continue
        theme_id = _id(theme, "id")
        for longread in theme.get("longreads") or []:
            if not isinstance(longread, dict):
                continue
            longread_id = _id(longread, "id")
            if not longread_id:
                continue
            longread_name = (longread.get("name") or "").strip()
            for exercise in longread.get("exercises") or []:
                if not isinstance(exercise, dict):
                    continue
                exercise_id = _id(exercise, "id")
                if not exercise_id:
                    continue
                activity = exercise.get("activity")
                out.append({
                    "course_id": course["id"],
                    "course_name": course["name"],
                    "course_archived": course["archived"],
                    "theme_id": theme_id,
                    "longread_id": longread_id,
                    "longread_name": longread_name,
                    "exercise_id": exercise_id,
                    "title": (exercise.get("name") or "").strip() or longread_name,
                    "kind": ((activity or {}).get("name") or "").strip()
                    if isinstance(activity, dict) else "",
                    "deadline": _instant(exercise, "deadline"),
                    "max_score": _number(exercise, "maxScore"),
                })
    return out


def parse_material_tasks(body: dict) -> list[dict]:
    out = []
    for item in body.get("items") or []:
        if not isinstance(item, dict):
            continue
        task_id = _id(item, "taskId")
        if not task_id:
            continue
        out.append({
            "task_id": task_id,
            "order": _integer(item, "order"),
            "name": (item.get("name") or "").strip(),
            "deadline": _instant(item.get("estimation") or {}, "deadline"),
        })
    return out


def parse_task(body: dict) -> dict | None:
    task_id = _id(body, "id")
    if not task_id:
        return None
    exercise = body.get("exercise")
    return {
        "id": task_id,
        "state": body.get("state"),
        "status": status_label(body.get("state")),
        "score": _number(body, "score"),
        "max_score": _number(body, "maxScore"),
        "late_days": _integer(body, "lateDays"),
        "deadline": _instant(body, "deadline"),
        "exercise_id": _id(exercise, "id") if isinstance(exercise, dict) else None,
    }


def deep_link(course_id: str, theme_id: str | None, longread_id: str | None) -> str:
    base = "https://my.centraluniversity.ru"
    if not course_id:
        return f"{base}/learn/courses"
    if not theme_id or not longread_id:
        return f"{base}/learn/courses/view/actual/{course_id}"
    return (f"{base}/learn/courses/view/actual/{course_id}"
            f"/themes/{theme_id}/longreads/{longread_id}")


# --------------------------------------------------------------------------
# сборка


def collect(api: Api, days: int, with_status: bool, log=lambda _m: None) -> dict:
    now = datetime.now(UTC)
    window_start = now - timedelta(days=days)
    window_end = now + timedelta(days=days)

    try:
        api.get("/micro-lms/students/me")
    except NetworkError:
        raise
    except ApiError as exc:
        raise SessionRejected(str(exc)) from None
    log("сессия принята, читаю курсы")

    courses = _paged(
        lambda **kw: api.get("/micro-lms/courses/student", **kw),
        COURSE_PAGE, MAX_COURSE_PAGES,
    )
    parsed_courses = parse_courses({"items": courses})
    log(f"курсов: {len(parsed_courses)}")

    exercises: list[dict] = []
    unreadable = 0
    for index, course in enumerate(parsed_courses, 1):
        try:
            body = api.get(f"/micro-lms/courses/{urllib.parse.quote(course['id'])}/overview")
        except ApiError as exc:
            unreadable += 1
            log(f"  курс {index}/{len(parsed_courses)} «{course['name']}» пропущен: {exc}")
            continue
        found = parse_exercises(body, course)
        exercises += found
        log(f"  курс {index}/{len(parsed_courses)}: {len(found)} работ")

    if parsed_courses and unreadable == len(parsed_courses):
        raise ApiError(0, f"ни один из {len(parsed_courses)} курсов не прочитан")

    entries = [
        e for e in exercises
        if e["deadline"] is not None and window_start <= e["deadline"] <= window_end
    ]
    entries.sort(key=lambda e: e["deadline"])

    for entry in entries:
        entry["link"] = deep_link(entry["course_id"], entry["theme_id"], entry["longread_id"])
        entry["task_id"] = None
        entry["status"] = "статус ?" if with_status else "не запрашивался"
        entry["state"] = None
        entry["score"] = None
        entry["late_days"] = None
        entry["task_deadline"] = None
        entry["status_error"] = None

    if with_status and entries:
        log(f"работ в окне ±{days} дн: {len(entries)}, тяну статусы")
        materials_cache: dict[str, list[dict]] = {}
        for index, entry in enumerate(entries, 1):
            longread_id = entry["longread_id"]
            if longread_id not in materials_cache:
                try:
                    materials_cache[longread_id] = parse_material_tasks({
                        "items": _paged(
                            lambda lid=longread_id, **kw: api.get(
                                f"/micro-lms/longreads/{urllib.parse.quote(lid)}/materials",
                                **kw,
                            ),
                            MATERIAL_PAGE, MAX_MATERIAL_PAGES,
                        )
                    })
                except ApiError as exc:
                    materials_cache[longread_id] = []
                    entry["status_error"] = f"материалы недоступны: {exc}"
            task_id = _match_task(materials_cache[longread_id], entry["title"])
            if task_id is None:
                entry["status_error"] = entry["status_error"] or "taskId не найден в материалах"
                log(f"  {index}/{len(entries)}: без taskId — {entry['title'][:40]}")
                continue
            entry["task_id"] = task_id
            try:
                task = parse_task(api.get(f"/micro-lms/tasks/{urllib.parse.quote(task_id)}"))
            except ApiError as exc:
                entry["status_error"] = f"задача недоступна: {exc}"
                continue
            if task is None:
                entry["status_error"] = "пустой ответ задачи"
                continue
            if task["exercise_id"] and task["exercise_id"] != entry["exercise_id"]:
                entry["status_error"] = "taskId относится к другой работе"
                continue
            entry["state"] = task["state"]
            entry["status"] = task["status"]
            entry["score"] = task["score"]
            entry["late_days"] = task["late_days"]
            entry["task_deadline"] = task["deadline"]
            log(f"  {index}/{len(entries)}: {task['status']}")

    return {
        "generated_at": now,
        "window_start": window_start,
        "window_end": window_end,
        "days": days,
        "with_status": with_status,
        "requests": api.requests,
        "courses": parsed_courses,
        "entries": entries,
    }


def _match_task(materials: list[dict], title: str) -> str | None:
    wanted = title.strip()
    for item in materials:
        if item["name"] == wanted:
            return item["task_id"]
    for item in materials:
        if item["name"].lower() == wanted.lower():
            return item["task_id"]
    if len(materials) == 1:
        return materials[0]["task_id"]
    return None


# --------------------------------------------------------------------------
# вывод


def num(value: float | None) -> str:
    if value is None:
        return "—"
    return f"{value:g}"


def local(moment: datetime | None) -> str:
    if moment is None:
        return "—"
    return moment.astimezone().strftime("%Y-%m-%d %H:%M %Z")


def relative(moment: datetime | None, now: datetime) -> str:
    if moment is None:
        return ""
    delta = moment - now
    seconds = int(delta.total_seconds())
    ahead = seconds >= 0
    minutes = abs(seconds) // 60
    if minutes < 60:
        span = f"{minutes} мин"
    elif minutes < 60 * 24:
        span = f"{minutes // 60} ч {minutes % 60} мин"
    else:
        span = f"{minutes // (60 * 24)} дн {minutes % (60 * 24) // 60} ч"
    return f"через {span}" if ahead else f"просрочено {span}"


def render_text(report: dict) -> str:
    now = datetime.now(UTC)
    entries = report["entries"]
    lines: list[str] = []

    lines.append(
        f"CU LMS · дедлайны с {local(report['window_start'])} "
        f"по {local(report['window_end'])}"
    )
    lines.append(
        f"запросов к API: {report['requests']} · "
        f"работ в окне: {len(entries)}"
    )

    handed_in = sum(1 for e in entries if e["state"] in HANDED_IN)
    overdue = sum(1 for e in entries if e["deadline"] < now)
    ahead = sum(1 for e in entries if e["deadline"] >= now)
    unknown = sum(1 for e in entries if e["task_id"] is None or e["state"] is None)
    if report["with_status"]:
        lines.append(
            f"просрочено: {overdue} · впереди: {ahead} · "
            f"сдано/на проверке/оценено: {handed_in} · без статуса: {unknown}"
        )
    else:
        lines.append(f"просрочено: {overdue} · впереди: {ahead} · статусы не запрашивались")

    by_course: dict[str, int] = {}
    for entry in entries:
        by_course[entry["course_name"]] = by_course.get(entry["course_name"], 0) + 1
    if by_course:
        lines.append("")
        lines.append("по курсам:")
        for name, count in sorted(by_course.items(), key=lambda kv: (-kv[1], kv[0])):
            lines.append(f"  {count:>3}  {name}")

    lines.append("")
    lines.append("── работы по возрастанию дедлайна ──")
    for index, entry in enumerate(entries, 1):
        lines.append("")
        lines.append(f"{index}. {entry['title']}")
        lines.append(f"   дедлайн    {local(entry['deadline'])} ({relative(entry['deadline'], now)})")
        if entry["task_deadline"] and entry["task_deadline"] != entry["deadline"]:
            lines.append(f"   в задаче   {local(entry['task_deadline'])}")
        score = num(entry["score"])
        max_score = num(entry["max_score"])
        late = "—" if entry["late_days"] is None else f"{entry['late_days']} дн"
        lines.append(
            f"   статус     {entry['status']} · оценка {score} из {max_score} · lateDays {late}"
        )
        if entry["kind"]:
            lines.append(f"   тип        {entry['kind']}")
        archived = " (архивный)" if entry["course_archived"] else ""
        lines.append(f"   курс       {entry['course_name']}{archived} · id {entry['course_id']}")
        lines.append(
            f"   тема       {entry['theme_id'] or '—'} · "
            f"лонгрид {entry['longread_name'] or '—'} · id {entry['longread_id']}"
        )
        lines.append(
            f"   ids        exercise {entry['exercise_id']} · task {entry['task_id'] or '—'}"
        )
        if entry["status_error"]:
            lines.append(f"   примечание {entry['status_error']}")
        lines.append(f"   ссылка     {entry['link']}")

    lines.append("")
    return "\n".join(lines)


def render_json(report: dict) -> str:
    def convert(value):
        if isinstance(value, datetime):
            return value.astimezone(UTC).isoformat().replace("+00:00", "Z")
        raise TypeError(type(value))

    payload = dict(report)
    payload["note"] = "cookie в файл не попадает"
    return json.dumps(payload, ensure_ascii=False, indent=2, default=convert)


# --------------------------------------------------------------------------
# вход


def ask_cookie() -> str:
    print("Cookie bff.cookie берётся из браузера: DevTools → Application → "
          "Cookies → my.centraluniversity.ru.", file=sys.stderr)
    print("Вставка скрыта, значение живёт только до конца запуска.", file=sys.stderr)
    try:
        raw = getpass.getpass("bff.cookie (ввод не отображается): ")
    except (EOFError, KeyboardInterrupt):
        raise SystemExit("\nввод отменён") from None
    cookie = extract_cookie(raw)
    if cookie is None:
        raise SystemExit(
            "не похоже на cookie: нужно значение bff.cookie длиной "
            f"{MIN_COOKIE_LEN}–{MAX_COOKIE_LEN} символов"
        )
    return cookie


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Полный отчёт по дедлайнам CU LMS за окно ±N дней.",
    )
    parser.add_argument("--days", type=int, default=14,
                        help="полуширина окна в сутках (по умолчанию 14)")
    parser.add_argument("--no-status", action="store_true",
                        help="не запрашивать статусы, оценки и lateDays")
    parser.add_argument("--json", metavar="PATH",
                        help="сохранить машинный дамп в файл; «-» — только JSON в stdout")
    parser.add_argument("--delay", type=float, default=0.2,
                        help="пауза между запросами, секунды (по умолчанию 0.2)")
    args = parser.parse_args(argv)

    if args.days < 0:
        parser.error("--days не может быть отрицательным")
    if args.delay < 0:
        parser.error("--delay не может быть отрицательным")

    cookie = ask_cookie()
    api = Api(cookie, delay=args.delay, log=lambda m: print(m, file=sys.stderr))
    try:
        report = collect(api, args.days, not args.no_status)
    except SessionRejected as exc:
        print(f"\nLMS не принял сессию: {exc}\n"
              "Значение bff.cookie устарело — скопируйте его из браузера заново.",
              file=sys.stderr)
        return 2
    except ApiError as exc:
        print(f"\nНе удалось получить данные: {exc}", file=sys.stderr)
        return 3

    if args.json == "-":
        print(render_json(report))
        return 0

    print(render_text(report))

    if args.json:
        try:
            with open(args.json, "w", encoding="utf-8") as handle:
                handle.write(render_json(report) + "\n")
        except OSError as exc:
            print(f"не удалось записать {args.json}: {exc}", file=sys.stderr)
            return 4
        print(f"JSON: {args.json}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
