#!/usr/bin/env python3
"""Тесты скрипта deadlines.py: разбор cookie, сборка отчёта, HTTP-ошибки.

Запуск: python3 cu-widget/scripts/test_deadlines.py
Сервер поднимается локальный, настоящий LMS не нужен.
"""
import json
import os
import sys
import threading
import unittest
from datetime import UTC, datetime, timedelta
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import deadlines

COOKIE = "abc123def456"


def iso(moment: datetime) -> str:
    return moment.astimezone(UTC).isoformat().replace("+00:00", "Z")


class FakeLms:
    """Отдаёт заранее заданные ответы и запоминает запросы."""

    def __init__(self, routes):
        self.routes = routes
        self.seen = []
        outer = self

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                parsed = urlparse(self.path)
                outer.seen.append((parsed.path, parse_qs(parsed.query),
                                   self.headers.get("Cookie")))
                if self.headers.get("Cookie") != f"bff.cookie={COOKIE}":
                    self.send_response(401)
                    self.end_headers()
                    self.wfile.write(b'{"error":"unauthorized"}')
                    return
                body = outer.routes.get(parsed.path)
                if body is None:
                    self.send_response(404)
                    self.end_headers()
                    self.wfile.write(b'{"error":"not found"}')
                    return
                payload = json.dumps(body).encode()
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

            def log_message(self, *_args):
                pass

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    @property
    def base(self):
        host, port = self.server.server_address
        return f"http://{host}:{port}/api"

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, *_exc):
        self.server.shutdown()
        self.server.server_close()


class CookieTest(unittest.TestCase):
    def test_plain_value(self):
        self.assertEqual(deadlines.extract_cookie(COOKIE), COOKIE)

    def test_named_pair(self):
        self.assertEqual(deadlines.extract_cookie(f"bff.cookie={COOKIE}"), COOKIE)

    def test_header_with_quotes_and_other_pairs(self):
        raw = f'Cookie: other=1; bff.cookie="{COOKIE}"; sink=2'
        self.assertEqual(deadlines.extract_cookie(raw), COOKIE)

    def test_rejects_junk(self):
        self.assertIsNone(deadlines.extract_cookie(""))
        self.assertIsNone(deadlines.extract_cookie(None))
        self.assertIsNone(deadlines.extract_cookie("short"))
        self.assertIsNone(deadlines.extract_cookie("a=1; b=2"))
        self.assertIsNone(deadlines.extract_cookie("значение с пробелами"))


class CollectTest(unittest.TestCase):
    def build_routes(self):
        return self.sample_routes()

    def sample_routes(self):
        now = datetime.now(UTC)
        inside = iso(now + timedelta(days=2))
        overdue = iso(now - timedelta(days=5))
        far = iso(now + timedelta(days=40))
        routes = {
            "/api/micro-lms/students/me": {"id": "s1", "name": "Студент"},
            "/api/micro-lms/courses/student": {
                "items": [
                    {"id": 1131, "name": "Основы Python", "isArchived": False},
                    {"id": 77, "name": "Старый курс", "isArchived": True},
                ],
                "paging": {"totalCount": 2},
            },
            "/api/micro-lms/courses/1131/overview": {
                "themes": [{
                    "id": 10085,
                    "longreads": [{
                        "id": 32756,
                        "name": "Неделя 4",
                        "exercises": [
                            {"id": 1, "name": "ДЗ №4 «Функции»",
                             "activity": {"name": "Домашнее задание"},
                             "deadline": inside, "maxScore": 10},
                            {"id": 2, "name": "ДЗ №1",
                             "activity": {"name": "Домашнее задание"},
                             "deadline": overdue, "maxScore": 5},
                            {"id": 3, "name": "ДЗ №9",
                             "activity": {"name": "Домашнее задание"},
                             "deadline": far, "maxScore": 10},
                            {"id": 4, "name": "Без дедлайна",
                             "activity": {"name": "Тест"}},
                        ],
                    }],
                }],
            },
            "/api/micro-lms/courses/77/overview": {
                "themes": [{"id": 5, "longreads": [{"id": 6, "name": "Л1",
                                                    "exercises": [
                                                        {"id": 7, "name": "Старая работа",
                                                         "deadline": overdue,
                                                         "maxScore": 100},
                                                    ]}]}],
            },
            "/api/micro-lms/longreads/32756/materials": {
                "items": [
                    {"name": "ДЗ №1", "taskId": 901, "order": 1},
                    {"name": "ДЗ №4 «Функции»", "taskId": 904, "order": 4},
                    {"name": "ДЗ №9", "taskId": 909, "order": 9},
                ],
                "paging": {"totalCount": 3},
            },
            "/api/micro-lms/longreads/6/materials": {
                "items": [{"name": "Старая работа", "taskId": 700}],
                "paging": {"totalCount": 1},
            },
            "/api/micro-lms/tasks/901": {
                "id": 901, "state": "evaluated", "score": 4,
                "lateDays": 2, "exercise": {"id": 2},
                "deadline": overdue,
            },
            "/api/micro-lms/tasks/904": {
                "id": 904, "state": "backlog", "score": None,
                "exercise": {"id": 1}, "deadline": inside,
            },
            "/api/micro-lms/tasks/700": {
                "id": 700, "state": "failed", "score": 0,
                "lateDays": 5, "exercise": {"id": 7},
            },
        }
        return routes

    def test_report_window_sort_and_fields(self):
        with FakeLms(self.build_routes()) as lms:
            api = deadlines.Api(COOKIE, base=lms.base, delay=0.0)
            report = deadlines.collect(api, days=14, with_status=True)

        entries = report["entries"]
        # Архивный курс попадает в окно тоже: скрипт не фильтрует, только помечает.
        self.assertEqual([e["exercise_id"] for e in entries], ["2", "7", "1"])
        first, archived, upcoming = entries

        self.assertEqual(first["title"], "ДЗ №1")
        self.assertEqual(first["course_name"], "Основы Python")
        self.assertEqual(first["theme_id"], "10085")
        self.assertEqual(first["longread_id"], "32756")
        self.assertEqual(first["task_id"], "901")
        self.assertEqual(first["status"], "оценено")
        self.assertEqual(first["score"], 4.0)
        self.assertEqual(first["late_days"], 2)
        self.assertEqual(first["link"],
                         "https://my.centraluniversity.ru/learn/courses/view/actual/1131"
                         "/themes/10085/longreads/32756")

        self.assertTrue(archived["course_archived"])
        self.assertEqual(archived["status"], "не сдано")

        self.assertEqual(upcoming["status"], "не начато")
        self.assertEqual(upcoming["max_score"], 10.0)
        self.assertIsNone(upcoming["score"])

        self.assertEqual(len(report["courses"]), 2)
        self.assertTrue(report["entries"][0]["deadline"] < datetime.now(UTC))

    def test_statuses_skip_when_disabled(self):
        with FakeLms(self.build_routes()) as lms:
            api = deadlines.Api(COOKIE, base=lms.base, delay=0.0)
            report = deadlines.collect(api, days=14, with_status=False)
        paths = [path for path, _q, _c in lms.seen]
        self.assertFalse([p for p in paths if p.startswith("/api/micro-lms/tasks/")])
        self.assertFalse([p for p in paths if "/materials" in p])
        self.assertTrue(all(e["task_id"] is None for e in report["entries"]))

    def test_materials_fetched_once_per_longread(self):
        with FakeLms(self.build_routes()) as lms:
            api = deadlines.Api(COOKIE, base=lms.base, delay=0.0)
            deadlines.collect(api, days=14, with_status=True)
        paths = [path for path, _q, _c in lms.seen]
        self.assertEqual(paths.count("/api/micro-lms/longreads/32756/materials"), 1)

    def test_all_courses_unreadable_raises(self):
        routes = self.build_routes()
        del routes["/api/micro-lms/courses/1131/overview"]
        del routes["/api/micro-lms/courses/77/overview"]
        with FakeLms(routes) as lms:
            api = deadlines.Api(COOKIE, base=lms.base, delay=0.0)
            with self.assertRaises(deadlines.ApiError):
                deadlines.collect(api, days=14, with_status=True)

    def test_unauthorized(self):
        with FakeLms({}) as lms:
            api = deadlines.Api("wrongcookie999", base=lms.base, delay=0.0)
            with self.assertRaises(deadlines.SessionRejected):
                deadlines.collect(api, days=14, with_status=True)

    def test_render_text_and_json(self):
        with FakeLms(self.build_routes()) as lms:
            api = deadlines.Api(COOKIE, base=lms.base, delay=0.0)
            report = deadlines.collect(api, days=14, with_status=True)
        text = deadlines.render_text(report)
        self.assertIn("ДЗ №4 «Функции»", text)
        self.assertIn("просрочено", text)
        self.assertIn("link", text.lower().replace("ссылка", "link"))
        self.assertNotIn(COOKIE, text)

        payload = json.loads(deadlines.render_json(report))
        self.assertEqual(len(payload["entries"]), 3)
        self.assertNotIn(COOKIE, deadlines.render_json(report))
        self.assertTrue(payload["entries"][0]["deadline"].endswith("Z"))


class MainTest(unittest.TestCase):
    def routes(self):
        now = datetime.now(UTC)
        return {
            "/api/micro-lms/students/me": {"id": "s1"},
            "/api/micro-lms/courses/student": {
                "items": [{"id": 1, "name": "Курс", "isArchived": False}],
                "paging": {"totalCount": 1},
            },
            "/api/micro-lms/courses/1/overview": {
                "themes": [{"id": 2, "longreads": [{
                    "id": 3, "name": "Лонгрид",
                    "exercises": [{"id": 4, "name": "Работа",
                                   "activity": {"name": "Домашнее задание"},
                                   "deadline": iso(now + timedelta(days=1)),
                                   "maxScore": 10}],
                }]}],
            },
            "/api/micro-lms/longreads/3/materials": {
                "items": [{"name": "Работа", "taskId": 5}],
                "paging": {"totalCount": 1},
            },
            "/api/micro-lms/tasks/5": {
                "id": 5, "state": "backlog", "score": None, "exercise": {"id": 4},
            },
        }

    def run_main(self, cookie, argv):
        import io

        out, err = io.StringIO(), io.StringIO()
        old_base = deadlines.BASE_URL
        old_getpass = deadlines.getpass.getpass
        old_stdout, old_stderr = sys.stdout, sys.stderr
        with FakeLms(self.routes()) as lms:
            try:
                deadlines.BASE_URL = lms.base
                deadlines.getpass.getpass = lambda _prompt="": cookie
                sys.stdout, sys.stderr = out, err
                code = deadlines.main(argv)
            finally:
                sys.stdout, sys.stderr = old_stdout, old_stderr
                deadlines.BASE_URL = old_base
                deadlines.getpass.getpass = old_getpass
        return code, out.getvalue(), err.getvalue()

    def test_reports_and_exit_zero(self):
        code, out, err = self.run_main(COOKIE, ["--days", "14", "--delay", "0"])
        self.assertEqual(code, 0)
        self.assertIn("Работа", out)
        self.assertIn("ссылка", out)
        self.assertIn("просрочено", out)
        self.assertNotIn(COOKIE, out + err)

    def test_json_stdout_only(self):
        code, out, _err = self.run_main(
            COOKIE, ["--days", "14", "--delay", "0", "--json", "-"])
        self.assertEqual(code, 0)
        payload = json.loads(out)
        self.assertEqual(len(payload["entries"]), 1)
        self.assertEqual(payload["entries"][0]["status"], "не начато")

    def test_bad_cookie_exit_two(self):
        code, _out, err = self.run_main(
            "wrongcookie999", ["--days", "14", "--delay", "0"])
        self.assertEqual(code, 2)
        self.assertIn("не принял сессию", err)


class MatchTaskTest(unittest.TestCase):
    def test_exact_case_insensitive_and_single(self):
        materials = [
            {"task_id": "1", "name": "ДЗ 1"},
            {"task_id": "2", "name": "ДЗ №2 «Списки»"},
        ]
        self.assertEqual(deadlines._match_task(materials, "ДЗ 1"), "1")
        self.assertEqual(deadlines._match_task(materials, "дз №2 «списки»"), "2")
        self.assertIsNone(deadlines._match_task(materials, "ДЗ 3"))
        self.assertEqual(deadlines._match_task([{"task_id": "9", "name": "Тест"}], "Итоговый тест"), "9")


class ParseTest(unittest.TestCase):
    def test_instant_variants(self):
        self.assertEqual(
            deadlines._instant({"deadline": "2026-11-18T20:59:00Z"}, "deadline"),
            datetime(2026, 11, 18, 20, 59, tzinfo=UTC),
        )
        self.assertEqual(
            deadlines._instant({"deadline": "2026-11-18T23:59:00+03:00"}, "deadline"),
            datetime(2026, 11, 18, 20, 59, tzinfo=UTC),
        )
        self.assertIsNone(deadlines._instant({"deadline": "потом"}, "deadline"))
        self.assertIsNone(deadlines._instant({}, "deadline"))

    def test_status_labels(self):
        self.assertEqual(deadlines.status_label("review"), "на проверке")
        self.assertEqual(deadlines.status_label("weird"), "статус ?")
        self.assertEqual(deadlines.status_label(None), "статус ?")


if __name__ == "__main__":
    unittest.main(verbosity=2)
