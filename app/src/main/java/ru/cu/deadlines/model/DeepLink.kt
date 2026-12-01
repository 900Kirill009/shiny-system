package ru.cu.deadlines.model

/**
 * Ссылки внутрь LMS. На страницу работы ведёт путь
 * /learn/courses/view/actual/{course}/themes/{theme}/longreads/{longread},
 * поэтому из дерева курса запоминаем ещё и идентификатор темы.
 */
object DeepLink {

    const val BASE = "https://my.centraluniversity.ru"

    fun exercise(entry: Entry): String = exercise(entry.courseId, entry.themeId, entry.longreadId)

    fun exercise(courseId: String, themeId: String?, longreadId: String?): String {
        if (courseId.isBlank()) return "$BASE/learn/courses"
        val theme = themeId?.takeIf { it.isNotBlank() } ?: return course(courseId)
        val longread = longreadId?.takeIf { it.isNotBlank() } ?: return course(courseId)
        return "$BASE/learn/courses/view/actual/$courseId/themes/$theme/longreads/$longread"
    }

    fun course(courseId: String): String =
        if (courseId.isBlank()) "$BASE/learn/courses"
        else "$BASE/learn/courses/view/actual/$courseId"
}
