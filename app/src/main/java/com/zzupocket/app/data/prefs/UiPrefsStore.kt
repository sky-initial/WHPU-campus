package com.zzupocket.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zzupocket.app.core.WeekSettings
import com.zzupocket.app.core.WeekSource
import com.zzupocket.app.core.WeekStartDay
import com.zzupocket.app.data.whpu.WhpuQuery
import com.zzupocket.app.data.whpu.WhpuTerm
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** 课程格里显示哪些内容（默认「课名 + 老师 + @地点」，可在课表设置按需精简） */
enum class CourseTextMode {
    NAME,
    NAME_ROOM,
    NAME_TEACHER_ROOM,
}

/** 格子密度：影响行高与字号（9sp 太小，标准档提到 11sp） */
enum class GridDensity { COMPACT, STANDARD, COMFORTABLE }

/** 课程配色：多彩（按课程代码取色）/ 单色（统一用主题色） */
enum class CourseColorMode { COLORFUL, SINGLE }

/** 整张课表的自动配色色盘（仅在多彩模式、未对单门课单独改色时生效） */
enum class CoursePalettePreset(val label: String) {
    STYLE_DEFAULT("跟随界面风格"),
    VIBRANT("活力多巴胺"),
    PASTEL("清新马卡龙"),
    MORANDI("高级莫兰迪"),
    CANDY("糖果霓虹"),
}

/** 课表壁纸遮罩色调：自动跟随深浅主题 / 暗色压底 / 浅色压底 */
enum class BackgroundScrimTone(val label: String) {
    AUTO("跟随主题"),
    DARK("暗色压底"),
    LIGHT("浅色压底"),
}

/**
 * 课程块描边。
 *
 * 虚线用于把相邻、颜色接近的课程块分开，避免"连成一片"看不出边界。
 * 这里刻意把原来的「显示网格线」开关合并进来 —— 它本质就是同一种东西的实线形式。
 */
enum class BlockBorder { NONE, SOLID, DASHED }

/** 深浅色：跟随系统 / 始终浅色 / 始终深色 */
enum class DarkMode { SYSTEM, LIGHT, DARK }

/**
 * 全应用视觉风格体系（外观设置中自由切换）：
 * - [TACTILE]：硬件原子质感（默认）—— 哑光石膏/钛黑基底 + 雕塑高对比模块 + 精密机械仪表
 * - [FLUID]：流体光感 —— 顶部呼吸环境光晕 + 透光玻璃层级
 * - [EDITORIAL]：瑞士极简编辑风 —— 纯净画布 + 0.5dp 建筑细线 + 去冗余边框
 */
enum class AppVisualStyle { TACTILE, FLUID, EDITORIAL }

/**
 * 全应用配色预设。
 *
 * [DYNAMIC] = 跟随系统壁纸的动态取色（最接近原生 Android 的默认观感）；
 * 其余每一项都是**一个种子色**，由 Material 3 算法（HCT）算出整套浅/深配色，
 * 所以颜色之间的关系是"原生那套"，而不是随手挑的色。
 */
enum class ThemePreset(val seedArgb: Int?) {
    DYNAMIC(null),
    PURPLE(0xFF6750A4.toInt()),
    BLUE(0xFF1A73E8.toInt()),
    TEAL(0xFF00838F.toInt()),
    GREEN(0xFF2E7D32.toInt()),
    AMBER(0xFFE8710A.toInt()),
    PINK(0xFFD81B60.toInt()),
    GRAPHITE(0xFF546E7A.toInt()),
}

data class UiPrefs(
    /** 是否显示周六周日（关掉就是只显示工作日 5 列，列宽更宽、字更大） */
    val showWeekend: Boolean = true,
    val blockBorder: BlockBorder = BlockBorder.DASHED,
    val courseTextMode: CourseTextMode = CourseTextMode.NAME_TEACHER_ROOM,
    val density: GridDensity = GridDensity.STANDARD,
    /** "正在上的课"描边高亮 —— 借鉴 Sked 的 liveCourseOutline */
    val liveOutlineEnabled: Boolean = true,
    val liveOutlineWidth: Int = 2,
    val colorMode: CourseColorMode = CourseColorMode.COLORFUL,
    /** 整张课表的自动多彩配色方案 */
    val coursePalettePreset: CoursePalettePreset = CoursePalettePreset.STYLE_DEFAULT,
    /** 课程格子不透明度（null = 自动：无壁纸 100%，有壁纸 86%；手动范围 0.35f..1.0f） */
    val courseBlockOpacity: Float? = null,
    /** 壁纸遮罩色调 */
    val backgroundScrimTone: BackgroundScrimTone = BackgroundScrimTone.AUTO,
    /** 成绩满绩点手动纠错值（null = 自动匹配，兜底 5.0；手动范围 1.0f..10.0f） */
    val gpaScaleOverride: Float? = null,
    /** 手动指定入学年；为空则不过滤（早期版本会从学号推断，已经改掉了） */
    val enrollmentYearOverride: Int? = null,
    /** 自定义课表背景图的文件路径；null = 用默认背景 */
    val backgroundPath: String? = null,
    /** 壁纸浓淡：图片自身的不透明度 */
    val backgroundOpacity: Float = 0.7f,
    /** 壁纸模糊半径（dp），0 = 完全清晰 */
    val backgroundBlur: Float = 6f,
    /**
     * 底色浓度：图片上那层主题底色的强度，越大字越清楚。
     * 和 [backgroundOpacity] 是乘法关系 —— 70% × 40% 大约让照片保留四成强度，
     * 壁纸看得出来、正文也读得清。
     */
    val backgroundScrim: Float = 0.4f,
    /** 课表页的底部导航栏也一起透明（只有课表 tab 生效） */
    val wallpaperNavBar: Boolean = true,
    /**
     * 电价（元/度）。服务端的配置里虽然有个 "Electricity rate" 字段，
     * 但实测值是空的（show=false, value=null），所以只能手填。
     * 默认 0.568 是河南居民合表电价，和学校宿舍电费口径一致。
     */
    val energyPricePerKwh: Float = 0.568f,
    /** 每次换图 +1，用来让内存里的位图缓存失效 */
    val backgroundVersion: Int = 0,
    /** 全应用配色预设（默认跟随系统壁纸动态取色） */
    val themePreset: ThemePreset = ThemePreset.DYNAMIC,
    /** 深浅色（默认跟随系统） */
    val darkMode: DarkMode = DarkMode.SYSTEM,
    /** 全应用视觉风格（默认硬件原子质感） */
    val visualStyle: AppVisualStyle = AppVisualStyle.TACTILE,
    /**
     * 两个槽位**各自**的房间可读名（如"柳园20号楼 101"）。
     *
     * ⚠️ 为什么要分开存：照明与空调是两套独立表计，**可以是两个不同的房间** ——
     * 换校区试查、或者学校只回了"绑定房间"那一路时就会这样。
     * 以前只有一个 `roomLabel` 给两张卡共用，谁最后保存就覆盖谁：
     * 点一次「从学校账户读取」（只填照明那一路）就会把空调卡下面的房间名也写成照明那间，
     * 看起来像"怎么查都显示我自己寝室"。
     *
     * 留空表示没有可读名，界面会退回用内置房间表按房间 ID 反查，再退回直接显示 ID。
     */
    val lightRoomLabel: String? = null,
    val acRoomLabel: String? = null,
    /** 检测更新里被用户「不再提醒」的版本号（如 "0.33.0"）；null = 没屏蔽过任何版本 */
    val updateMutedVersion: String? = null,
    /** 已在「校园」Tab 提示过一次的待缴学费快照指纹；同一欠费状态仅提示一次 */
    val tuitionUnpaidDismissedFingerprint: String? = null,
) {
    val dayCount: Int get() = if (showWeekend) 7 else 5

    /** 当前生效的课程格子不透明度（未手动设置时：有壁纸 86%，无壁纸 100%） */
    fun effectiveCourseBlockOpacity(hasWallpaper: Boolean): Float =
        courseBlockOpacity?.coerceIn(0.35f, 1f) ?: if (hasWallpaper) 0.86f else 1f

    val cellHeightDp: Int
        get() = when (density) {
            GridDensity.COMPACT -> 48
            GridDensity.STANDARD -> 54
            GridDensity.COMFORTABLE -> 64
        }

    val courseFontSp: Float
        get() = when (density) {
            GridDensity.COMPACT -> 9.5f
            GridDensity.STANDARD -> 11f
            GridDensity.COMFORTABLE -> 12.5f
        }

    val roomFontSp: Float
        get() = when (density) {
            GridDensity.COMPACT -> 8f
            GridDensity.STANDARD -> 9f
            GridDensity.COMFORTABLE -> 10f
        }
}

private val Context.uiPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "ui_prefs")

class UiPrefsStore internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.uiPrefsStore)

    suspend fun queryTerm(query: WhpuQuery): WhpuTerm? =
        store.data.first()[queryTermKey(query)]?.let(WhpuTerm::fromSemesterId)

    suspend fun saveQueryTerm(query: WhpuQuery, term: WhpuTerm) = store.edit {
        it[queryTermKey(query)] = term.semesterId
    }

    val flow: Flow<UiPrefs> = store.data.map { p ->
        UiPrefs(
            showWeekend = p[KEY_SHOW_WEEKEND] ?: true,
            blockBorder = p[KEY_BLOCK_BORDER]?.let { runCatching { BlockBorder.valueOf(it) }.getOrNull() }
                ?: BlockBorder.DASHED,
            courseTextMode = p[KEY_TEXT_MODE]
                ?.let { runCatching { CourseTextMode.valueOf(it) }.getOrNull() }
                ?: CourseTextMode.NAME_TEACHER_ROOM,
            density = p[KEY_DENSITY]?.let { runCatching { GridDensity.valueOf(it) }.getOrNull() }
                ?: GridDensity.STANDARD,
            liveOutlineEnabled = p[KEY_LIVE_OUTLINE] ?: true,
            liveOutlineWidth = p[KEY_LIVE_OUTLINE_WIDTH] ?: 2,
            colorMode = p[KEY_COLOR_MODE]?.let { runCatching { CourseColorMode.valueOf(it) }.getOrNull() }
                ?: CourseColorMode.COLORFUL,
            coursePalettePreset = p[KEY_COURSE_PALETTE_PRESET]
                ?.let { runCatching { CoursePalettePreset.valueOf(it) }.getOrNull() }
                ?: CoursePalettePreset.STYLE_DEFAULT,
            courseBlockOpacity = p[KEY_COURSE_BLOCK_OPACITY]?.takeIf { it.isFinite() }?.coerceIn(0.35f, 1f),
            backgroundScrimTone = p[KEY_BG_SCRIM_TONE]
                ?.let { runCatching { BackgroundScrimTone.valueOf(it) }.getOrNull() }
                ?: BackgroundScrimTone.AUTO,
            gpaScaleOverride = p[KEY_GPA_SCALE_OVERRIDE]?.takeIf { it.isFinite() && it in 1.0f..10.0f },
            enrollmentYearOverride = p[KEY_ENROLL_YEAR]?.takeIf { it > 0 },
            backgroundPath = p[KEY_BG_PATH],
            backgroundOpacity = p[KEY_BG_OPACITY] ?: 0.7f,
            backgroundBlur = p[KEY_BG_BLUR] ?: 6f,
            backgroundScrim = p[KEY_BG_SCRIM] ?: 0.4f,
            wallpaperNavBar = p[KEY_BG_NAVBAR] ?: true,
            energyPricePerKwh = p[KEY_ENERGY_PRICE] ?: 0.568f,
            backgroundVersion = p[KEY_BG_VERSION] ?: 0,
            themePreset = p[KEY_THEME_PRESET]?.let { runCatching { ThemePreset.valueOf(it) }.getOrNull() }
                ?: ThemePreset.DYNAMIC,
            darkMode = p[KEY_DARK_MODE]?.let { runCatching { DarkMode.valueOf(it) }.getOrNull() }
                ?: DarkMode.SYSTEM,
            visualStyle = p[KEY_VISUAL_STYLE]?.let { runCatching { AppVisualStyle.valueOf(it) }.getOrNull() }
                ?: AppVisualStyle.TACTILE,
            lightRoomLabel = p[KEY_LIGHT_ROOM_LABEL]?.takeIf { it.isNotBlank() },
            acRoomLabel = p[KEY_AC_ROOM_LABEL]?.takeIf { it.isNotBlank() },
            updateMutedVersion = p[KEY_UPDATE_MUTED]?.takeIf { it.isNotBlank() },
            tuitionUnpaidDismissedFingerprint = p[KEY_TUITION_UNPAID_DISMISSED]?.takeIf { it.isNotBlank() },
        )
    }

    /** 「不再提醒」该版本的红点；传 null 清掉全部屏蔽（给设置里未来可能的"重新开启提醒"用） */
    suspend fun setUpdateMutedVersion(v: String?) =
        store.edit { p -> p[KEY_UPDATE_MUTED] = v.orEmpty() }

    /** 标记某次待缴学费状态已提示过一次，避免在「校园」Tab 重复打扰。 */
    suspend fun dismissTuitionUnpaidReminder(fingerprint: String) = store.edit { p ->
        p[KEY_TUITION_UNPAID_DISMISSED] = fingerprint
    }

    suspend fun setShowWeekend(v: Boolean) = store.edit { it[KEY_SHOW_WEEKEND] = v }
    suspend fun setBlockBorder(v: BlockBorder) = store.edit { it[KEY_BLOCK_BORDER] = v.name }
    suspend fun setCourseTextMode(v: CourseTextMode) = store.edit { it[KEY_TEXT_MODE] = v.name }
    suspend fun setDensity(v: GridDensity) = store.edit { it[KEY_DENSITY] = v.name }
    suspend fun setLiveOutline(v: Boolean) = store.edit { it[KEY_LIVE_OUTLINE] = v }
    suspend fun setLiveOutlineWidth(v: Int) = store.edit { it[KEY_LIVE_OUTLINE_WIDTH] = v }
    suspend fun setColorMode(v: CourseColorMode) = store.edit { it[KEY_COLOR_MODE] = v.name }
    suspend fun setCoursePalettePreset(v: CoursePalettePreset) = store.edit { it[KEY_COURSE_PALETTE_PRESET] = v.name }
    suspend fun setCourseBlockOpacity(v: Float?) = store.edit {
        if (v == null) it.remove(KEY_COURSE_BLOCK_OPACITY)
        else it[KEY_COURSE_BLOCK_OPACITY] = v.coerceIn(0.35f, 1f)
    }
    suspend fun setBackgroundScrimTone(v: BackgroundScrimTone) = store.edit { it[KEY_BG_SCRIM_TONE] = v.name }
    suspend fun setGpaScaleOverride(v: Float?) = store.edit {
        if (v == null) it.remove(KEY_GPA_SCALE_OVERRIDE)
        else it[KEY_GPA_SCALE_OVERRIDE] = v.coerceIn(1.0f, 10.0f)
    }
    suspend fun setEnrollmentYear(v: Int?) = store.edit {
        if (v == null) it.remove(KEY_ENROLL_YEAR) else it[KEY_ENROLL_YEAR] = v
    }

    /** 换背景图：路径 + 版本号一起写 */
    suspend fun setBackground(path: String) = store.edit { p ->
        p[KEY_BG_PATH] = path
        p[KEY_BG_VERSION] = (p[KEY_BG_VERSION] ?: 0) + 1
    }

    suspend fun setBackgroundOpacity(v: Float) = store.edit { p ->
        p[KEY_BG_OPACITY] = v.coerceIn(0.15f, 0.95f)
    }

    suspend fun setBackgroundBlur(v: Float) = store.edit { p ->
        p[KEY_BG_BLUR] = v.coerceIn(0f, 20f)
    }

    suspend fun setBackgroundScrim(v: Float) = store.edit { p ->
        p[KEY_BG_SCRIM] = v.coerceIn(0f, 0.9f)
    }

    suspend fun setWallpaperNavBar(v: Boolean) = store.edit { p -> p[KEY_BG_NAVBAR] = v }

    suspend fun setThemePreset(v: ThemePreset) = store.edit { p -> p[KEY_THEME_PRESET] = v.name }

    suspend fun setDarkMode(v: DarkMode) = store.edit { p -> p[KEY_DARK_MODE] = v.name }

    suspend fun setVisualStyle(v: AppVisualStyle) = store.edit { p -> p[KEY_VISUAL_STYLE] = v.name }

    /**
     * 写**其中一路**的房间可读名。
     *
     * 只传要改的那一路 —— 另一路的房间名必须原样留着：
     * 两路可以是不同房间（见 [UiPrefs.lightRoomLabel] 的说明），
     * 一起覆盖就是"查了别的房间却显示自己的寝室名"那个 bug。
     * [light]/[ac] 传空串表示清掉（界面会退回按房间 ID 反查）。
     */
    suspend fun setRoomLabels(light: String? = null, ac: String? = null) = store.edit { p ->
        if (light != null) {
            if (light.isBlank()) p.remove(KEY_LIGHT_ROOM_LABEL) else p[KEY_LIGHT_ROOM_LABEL] = light
        }
        if (ac != null) {
            if (ac.isBlank()) p.remove(KEY_AC_ROOM_LABEL) else p[KEY_AC_ROOM_LABEL] = ac
        }
    }

    suspend fun setEnergyPricePerKwh(v: Float) = store.edit { p ->
        p[KEY_ENERGY_PRICE] = v.coerceIn(0.1f, 5f)
    }

    // ── 教学周参数（按学期分开存）──────────────────────────────────────

    /**
     * 读某个学期的周次参数。
     *
     * 为什么按学期存：不同学期开学日期不同；而且用户"手改过"这件事必须跟着学期走，
     * 否则新学期会被上学期的旧值粘住。
     */
    suspend fun weekSettings(semesterId: Int): WeekSettings {
        val p = store.data.first()
        return WeekSettings(
            weekOneStart = p[weekOneKey(semesterId)]?.let { LocalDate.ofEpochDay(it) },
            startDay = p[weekStartDayKey(semesterId)]
                ?.let { v -> runCatching { WeekStartDay.valueOf(v) }.getOrNull() }
                ?: WeekStartDay.MONDAY,
            totalWeeks = p[weekTotalKey(semesterId)]?.takeIf { it in 1..30 },
            confirmed = p[weekConfirmedKey(semesterId)] ?: false,
            source = p[weekSourceKey(semesterId)]
                ?.let { v -> runCatching { WeekSource.valueOf(v) }.getOrNull() }
                ?: WeekSource.INFERRED,
        )
    }

    suspend fun saveWeekSettings(semesterId: Int, s: WeekSettings) = store.edit { p ->
        if (s.weekOneStart != null) {
            p[weekOneKey(semesterId)] = s.weekOneStart.toEpochDay()
        } else {
            p.remove(weekOneKey(semesterId))
        }
        p[weekStartDayKey(semesterId)] = s.startDay.name
        if (s.totalWeeks != null) {
            p[weekTotalKey(semesterId)] = s.totalWeeks
        } else {
            p.remove(weekTotalKey(semesterId))
        }
        p[weekConfirmedKey(semesterId)] = s.confirmed
        p[weekSourceKey(semesterId)] = s.source.name
    }

    /**
     * 一次性清理 0.31.6 及以前那枚"自动推断"的研究生锚点。
     *
     * 那枚锚点是用课表内容反推出来的，实测存在 +1 周的错误（第 7 周被算成第 8 周）；
     * 如果不清理，它会被新逻辑当成"用户已确认"，错误就永远留着。
     */
    suspend fun migrateLegacyWeekAnchor() {
        val p = store.data.first()
        if (p[KEY_WEEK_SETTINGS_MIGRATED] == true) return
        store.edit { e ->
            e.remove(KEY_GMS_WEEK_ONE)
            e.remove(KEY_GMS_ANCHOR_TERM)
            e[KEY_WEEK_SETTINGS_MIGRATED] = true
        }
    }

    /** 清掉某学期的周次参数（「重置为自动值」用）：下次进入按「教务校历 → 推断」重填 */
    suspend fun clearWeekSettings(semesterId: Int) = store.edit { p ->
        p.remove(weekOneKey(semesterId))
        p.remove(weekStartDayKey(semesterId))
        p.remove(weekTotalKey(semesterId))
        p.remove(weekConfirmedKey(semesterId))
        p.remove(weekSourceKey(semesterId))
    }

    /** 恢复默认壁纸：清掉图片和所有调节项，版本号照旧 +1（缓存一样要失效） */
    suspend fun clearBackground() = store.edit { p ->
        p.remove(KEY_BG_PATH)
        p.remove(KEY_BG_OPACITY)
        p.remove(KEY_BG_BLUR)
        p.remove(KEY_BG_SCRIM)
        p[KEY_BG_VERSION] = (p[KEY_BG_VERSION] ?: 0) + 1
    }

    private companion object {
        fun queryTermKey(query: WhpuQuery) = intPreferencesKey("whpu_query_term_${query.name.lowercase()}")
        val KEY_SHOW_WEEKEND = booleanPreferencesKey("show_weekend")
        val KEY_BLOCK_BORDER = stringPreferencesKey("block_border")
        val KEY_TEXT_MODE = stringPreferencesKey("course_text_mode")
        val KEY_DENSITY = stringPreferencesKey("grid_density")
        val KEY_LIVE_OUTLINE = booleanPreferencesKey("live_outline")
        val KEY_LIVE_OUTLINE_WIDTH = intPreferencesKey("live_outline_width")
        val KEY_COLOR_MODE = stringPreferencesKey("color_mode")
        val KEY_COURSE_PALETTE_PRESET = stringPreferencesKey("course_palette_preset")
        val KEY_COURSE_BLOCK_OPACITY = floatPreferencesKey("course_block_opacity")
        val KEY_BG_SCRIM_TONE = stringPreferencesKey("grid_bg_scrim_tone")
        val KEY_GPA_SCALE_OVERRIDE = floatPreferencesKey("gpa_scale_override")
        val KEY_ENROLL_YEAR = intPreferencesKey("enrollment_year")
        val KEY_BG_PATH = stringPreferencesKey("grid_bg_path")
        val KEY_BG_OPACITY = floatPreferencesKey("grid_bg_opacity")
        val KEY_BG_BLUR = floatPreferencesKey("grid_bg_blur")
        val KEY_BG_SCRIM = floatPreferencesKey("grid_bg_scrim")
        val KEY_BG_NAVBAR = booleanPreferencesKey("grid_bg_navbar")
        val KEY_ENERGY_PRICE = floatPreferencesKey("energy_price_per_kwh")
        val KEY_BG_VERSION = intPreferencesKey("grid_bg_version")
        val KEY_THEME_PRESET = stringPreferencesKey("theme_preset")
        val KEY_DARK_MODE = stringPreferencesKey("dark_mode")
        val KEY_VISUAL_STYLE = stringPreferencesKey("visual_style")

        /** 旧的单槽位房间名（历史遗留）：已不再读写，留着只是没去动老用户的存储 */
        val KEY_LIGHT_ROOM_LABEL = stringPreferencesKey("light_room_label")
        val KEY_AC_ROOM_LABEL = stringPreferencesKey("ac_room_label")
        val KEY_UPDATE_MUTED = stringPreferencesKey("update_muted_version")
        val KEY_TUITION_UNPAID_DISMISSED = stringPreferencesKey("tuition_unpaid_dismissed_fingerprint")

        /** 旧版（0.31.6 及以前）研究生周次锚点：只保留键名用于一次性清理 */
        val KEY_GMS_WEEK_ONE = androidx.datastore.preferences.core.longPreferencesKey("gms_week_one_epoch_day")
        val KEY_GMS_ANCHOR_TERM = stringPreferencesKey("gms_anchor_term")

        /** 一次性迁移标记：老锚点已清理（见 [UiPrefsStore.migrateLegacyWeekAnchor]） */
        val KEY_WEEK_SETTINGS_MIGRATED = booleanPreferencesKey("week_settings_migrated_v1")

        // 教学周参数按学期分开存：键名里带学期 id
        fun weekOneKey(semesterId: Int) = androidx.datastore.preferences.core.longPreferencesKey("week_one_$semesterId")
        fun weekStartDayKey(semesterId: Int) = stringPreferencesKey("week_start_day_$semesterId")
        fun weekTotalKey(semesterId: Int) = intPreferencesKey("week_total_$semesterId")
        fun weekConfirmedKey(semesterId: Int) = booleanPreferencesKey("week_confirmed_$semesterId")
        fun weekSourceKey(semesterId: Int) = stringPreferencesKey("week_source_$semesterId")
    }
}
