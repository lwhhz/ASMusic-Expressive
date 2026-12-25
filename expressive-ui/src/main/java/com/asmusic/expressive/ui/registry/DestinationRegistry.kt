package com.asmusic.expressive.ui.registry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import kotlin.reflect.KClass

/**
 * 目的地注册表：类型化路由 → 页面构建器。新增页面时注册一个构建器，
 * 不再扩大 `ExpressiveApp` 的中央 `when`。
 */
@Stable
class DestinationRegistry {
    private val builders = linkedMapOf<KClass<*>, @Composable (Any, AppController, AppUiState) -> Unit>()

    @Suppress("UNCHECKED_CAST")
    fun <R : Any> register(
        type: KClass<R>,
        builder: @Composable (route: R, controller: AppController, state: AppUiState) -> Unit,
    ): DestinationRegistry =
        apply {
            builders[type] = { route, controller, state ->
                builder(route as R, controller, state)
            }
        }

    inline fun <reified R : Any> register(
        noinline builder: @Composable (route: R, controller: AppController, state: AppUiState) -> Unit,
    ): DestinationRegistry = register(R::class, builder)

    fun supports(route: Any): Boolean = builders.containsKey(route::class)

    /** 渲染 [route] 对应的页面；没有注册构建器时返回 false，由调用方决定兜底。 */
    @Composable
    fun Render(
        route: Any,
        controller: AppController,
        state: AppUiState,
    ): Boolean {
        val builder = builders[route::class] ?: return false
        builder(route, controller, state)
        return true
    }
}
