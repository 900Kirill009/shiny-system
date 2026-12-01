#!/usr/bin/env python3
"""Печатает инвентарь эндпоинтов из OpenAPI-спеки LMS.

Запуск: python3 cu-widget/scripts/inventory.py [--out cu-widget/docs/endpoints.md]

Зависимость одна: PyYAML. Скрипт ничего не пишет, кроме файла с отчётом.
"""
from __future__ import annotations

import argparse
import pathlib
import sys

import yaml

ROOT = pathlib.Path(__file__).resolve().parent.parent
SPEC = ROOT / "spec" / "lmsapi.re.openapi.yaml"

HTTP_METHODS = ("get", "post", "put", "patch", "delete", "head", "options")


def ref_name(node) -> str:
    if not isinstance(node, dict):
        return "-"
    if "$ref" in node:
        return str(node["$ref"]).split("/")[-1]
    if node.get("type") == "array":
        return f"array<{ref_name(node.get('items', {}))}>"
    if "allOf" in node and node["allOf"]:
        return "allOf:" + ",".join(ref_name(x) for x in node["allOf"])
    for key in ("oneOf", "anyOf"):
        if key in node:
            return key + ":" + ",".join(ref_name(x) for x in node[key])
    return str(node.get("type", "-"))


def params_of(op) -> str:
    out = []
    for p in op.get("parameters", []) or []:
        name = p.get("name") or ref_name(p)
        required = "!" if p.get("required") else ""
        out.append(f"{name}{required}")
    return ", ".join(out) if out else "-"


def responses_of(op) -> str:
    parts = []
    for code, resp in sorted((op.get("responses") or {}).items()):
        content = (resp or {}).get("content") or {}
        body = "-"
        for media in content.values():
            body = ref_name(media.get("schema", {}))
            break
        parts.append(f"{code}: {body}")
    return "<br>".join(parts) if parts else "-"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=str(ROOT / "docs" / "endpoints.md"))
    args = ap.parse_args()

    doc = yaml.safe_load(SPEC.read_text(encoding="utf-8"))
    info = doc.get("info", {})
    servers = [s.get("url") for s in doc.get("servers", [])]
    tags = [t.get("name") for t in doc.get("tags", [])]

    rows = []
    for path, item in sorted(doc.get("paths", {}).items()):
        for method, op in item.items():
            if method not in HTTP_METHODS:
                continue
            rows.append(
                {
                    "method": method.upper(),
                    "path": path,
                    "tags": ", ".join(op.get("tags") or []),
                    "op": op.get("operationId") or "-",
                    "params": params_of(op),
                    "responses": responses_of(op),
                    "summary": (op.get("summary") or "").strip(),
                }
            )

    lines = [
        "# Эндпоинты LMS API",
        "",
        "Файл сгенерирован `cu-widget/scripts/inventory.py` из",
        "[`spec/lmsapi.re.openapi.yaml`](../spec/lmsapi.re.openapi.yaml) — не править руками.",
        "",
        f"- Версия спеки: **{info.get('version')}**",
        f"- Сервер: {', '.join(s for s in servers if s) or '-'}",
        f"- Теги: {', '.join(t for t in tags if t) or '-'}",
        f"- Операций: **{len(rows)}**",
        "",
        "## Все операции",
        "",
        "| Метод | Путь | Тег | operationId | Параметры | Ответы |",
        "|---|---|---|---|---|---|",
    ]
    for r in rows:
        lines.append(
            f"| {r['method']} | `{r['path']}` | {r['tags']} | {r['op']} | {r['params']} | {r['responses']} |"
        )

    lines += [
        "",
        "## Что использует приложение",
        "",
        "| Нужно | Эндпоинт | Поля |",
        "|---|---|---|",
        "| Список курсов | `GET /micro-lms/courses/student` | `items[].id`, `items[].name`, `items[].isArchived` |",
        "| Дедлайны и темы | `GET /micro-lms/courses/{courseId}/overview` | `themes[].longreads[].exercises[].{id,name,activity.name,deadline,maxScore}` |",
        "| `taskId` задачи | `GET /micro-lms/longreads/{longreadId}/materials` | `items[].{name,order,taskId,estimation.deadline}` |",
        "| Статус задачи | `GET /micro-lms/tasks/{taskId}` | `state`, `score`, `lateDays`, `deadline`, `exercise.id` |",
        "",
        "Чего в спеке нет:",
        "",
        "- списка задач ученика (только задача по одному `taskId`);",
        "- уведомлений (`notification-hub` упоминается лишь в тексте ошибки);",
        "- push-канала.",
        "",
    ]

    out = pathlib.Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines), encoding="utf-8")
    print(f"операций: {len(rows)} → {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
