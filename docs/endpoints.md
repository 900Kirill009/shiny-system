# Эндпоинты LMS API

Файл сгенерирован `cu-widget/scripts/inventory.py` из
[`spec/lmsapi.re.openapi.yaml`](../spec/lmsapi.re.openapi.yaml) — не править руками.

- Версия спеки: **0.1.0**
- Сервер: https://my.centraluniversity.ru/api, {proto}://{host}:{port}/api
- Теги: student, courses, tasks
- Операций: **9**

## Все операции

| Метод | Путь | Тег | operationId | Параметры | Ответы |
|---|---|---|---|---|---|
| GET | `/micro-lms/content/download-link` | tasks | generateContentDownloadLink | FileNameQuery, VersionQuery | 200: GenerateContentDownloadLinkResponse<br>400: -<br>401: -<br>403: -<br>default: - |
| GET | `/micro-lms/courses/student` | courses | listStudentCourses | LimitQuery, OffsetQuery, PublicationStateFilterQuery | 200: ListStudentCoursesResponse<br>401: -<br>default: - |
| GET | `/micro-lms/courses/{courseId}` | courses | courseSummaryById | CourseIdPath | 200: CourseSummaryByIdResponse<br>400: -<br>401: -<br>404: -<br>default: - |
| GET | `/micro-lms/courses/{courseId}/overview` | courses | courseOverviewById | CourseIdPath | 200: CourseOverviewByIdResponse<br>400: -<br>401: -<br>404: -<br>default: - |
| GET | `/micro-lms/longreads/{longreadId}` | courses | longreadSummaryById | LongreadIdPath | 200: LongreadSummaryByIdResponse<br>400: -<br>401: -<br>404: -<br>default: - |
| GET | `/micro-lms/longreads/{longreadId}/materials` | courses | longreadMaterialsById | LongreadIdPath, LimitQuery, OffsetQuery | 200: LongreadMaterialsByIdResponse<br>400: -<br>401: -<br>404: -<br>default: - |
| GET | `/micro-lms/students/me` | student | currentStudent | - | 200: CurrentStudentResponse<br>401: -<br>default: - |
| GET | `/micro-lms/tasks/{taskId}` | tasks | taskById | TaskIdPath | 200: TaskByIdResponse<br>401: -<br>404: -<br>default: - |
| GET | `/micro-lms/themes/{themeId}` | courses | courseThemeSummaryById | ThemeIdPath | 200: CourseThemeSummaryByIdResponse<br>400: -<br>401: -<br>404: -<br>default: - |

## Что использует приложение

| Нужно | Эндпоинт | Поля |
|---|---|---|
| Список курсов | `GET /micro-lms/courses/student` | `items[].id`, `items[].name`, `items[].isArchived` |
| Дедлайны и темы | `GET /micro-lms/courses/{courseId}/overview` | `themes[].longreads[].exercises[].{id,name,activity.name,deadline,maxScore}` |
| `taskId` задачи | `GET /micro-lms/longreads/{longreadId}/materials` | `items[].{name,order,taskId,estimation.deadline}` |
| Статус задачи | `GET /micro-lms/tasks/{taskId}` | `state`, `score`, `lateDays`, `deadline`, `exercise.id` |

Чего в спеке нет:

- списка задач ученика (только задача по одному `taskId`);
- уведомлений (`notification-hub` упоминается лишь в тексте ошибки);
- push-канала.
