package com.zzupocket.app.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed

/** 共享元素过渡键常量，确保源卡片与目标页严格一致 */
object SharedKeys {
    const val CAMPUS_CARD = "whpu_shared_campus_card"
    const val ELECTRICITY = "whpu_shared_electricity"
    const val GRADES = "whpu_shared_grades"
    const val EXAMS = "whpu_shared_exams"
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
fun ProvideAnimatedVisibilityScope(
    scope: AnimatedVisibilityScope,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAnimatedVisibilityScope provides scope, content = content)
}

/**
 * 在 NavHost 共享容器内自动附加 `sharedBounds` 物理弹簧展开/收起动效；
 * 当页面被测试独立挂载在 NavHost 外时自动退化为无副作用空修饰符。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.sharedBoundsIfAvailable(key: String): Modifier = composed {
    val sharedScope = LocalSharedTransitionScope.current
    val visibilityScope = LocalAnimatedVisibilityScope.current
    if (sharedScope != null && visibilityScope != null) {
        with(sharedScope) {
            this@composed.sharedBounds(
                sharedContentState = rememberSharedContentState(key = key),
                animatedVisibilityScope = visibilityScope,
                boundsTransform = { _, _ ->
                    spring(
                        dampingRatio = 0.78f,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                },
            )
        }
    } else {
        this
    }
}
