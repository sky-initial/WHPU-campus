package com.zzupocket.app.ui.nav

/**
 * 导航路由的**唯一来源**。
 *
 * 为什么要单独立一个：桌面小组件点进来时要指定"落到哪一页"（点电量去电费页、点余额去校园卡页），
 * 而那些路由字符串原本是 `AppNav.kt` 里的 private 常量。如果组件那边自己写一遍字面量，
 * 两边迟早会写歪（改名时只改一处、另一处静默失效）。所以放在这里，两边都引它。
 */
object AppRoutes {

    /** 底部导航的 tab */
    const val TODAY = "today"
    const val SCHEDULE = "schedule"
    const val FOCUS = "focus"
    const val CAMPUS = "campus"

    /** 「更多」里的子页（不是 tab，进去之后底部导航栏会隐藏） */
    const val ELECTRICITY = "electricity"
    const val ELECTRICITY_WEB = "electricity_web"
    const val CLASS_DND = "class_dnd"
    const val EXAMS = "exams"
    const val CURRENT_EXAMS = "current_exams"
    const val CARD = "campus_card"
    const val CARD_WEB = "campus_card_web"
    const val TUITION = "tuition"
    const val TUITION_WEB = "tuition_web"
    const val SEAT = "library_seat"

    /**
     * 小组件带过来的路由 extra。
     *
     * MainActivity 读到它之后会**把它从 Intent 里删掉**：不删的话，转屏、切深色模式
     * 这类 Activity 重建会再次执行跳转，用户正看着明细时会被莫名弹回去。
     */
    const val EXTRA_ROUTE = "com.zzupocket.app.extra.ROUTE"

    // 兼容已放置的小组件；其 exams 入口始终查看当前课表学期。
    fun widgetDestination(route: String): String = if (route == EXAMS) CURRENT_EXAMS else route
}
